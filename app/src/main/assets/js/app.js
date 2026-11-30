
"use strict";

(() => {
    const terminal = document.getElementById("terminal");
    const output = document.getElementById("terminal-output");
    const input = document.getElementById("command-input");
    const prompt = document.getElementById("prompt");
    const systemStatus = document.getElementById("system-status");
    const currentDirectory = document.getElementById("current-directory");
    const footerState = document.getElementById("footer-state");

    if (!terminal || !output || !input) {
        console.error("TFM: Required terminal elements are missing.");
        return;
    }

    const APP_NAME = "TFM";
    const APP_VERSION = "1.0.0";

    const state = {
        history: [],
        historyIndex: -1,
        directory: "/",
        storageReady: false,
        storageWritable: false
    };

    function scrollToBottom() {
        output.scrollTop = output.scrollHeight;
    }

    function createLine(text, className = "output-line") {
        const line = document.createElement("div");

        line.className = className;
        line.textContent = String(text);

        output.appendChild(line);
        scrollToBottom();

        return line;
    }

    function print(text, type = "normal") {
        const classes = {
            normal: "output-line",
            success: "output-line output-success",
            error: "output-line output-error",
            warning: "output-line output-warning"
        };

        return createLine(
            text,
            classes[type] || classes.normal
        );
    }

    function printCommand(command) {
        createLine(
            `${prompt.textContent.trim()} ${command}`,
            "command-history"
        );
    }

    function setStatus(status) {
        footerState.textContent = status;

        if (systemStatus) {
            systemStatus.textContent =
                status === "IDLE" ? "READY" : status;
        }
    }

    function clearTerminal() {
        output.replaceChildren();
        scrollToBottom();
    }

    function updateDirectoryDisplay() {
        currentDirectory.textContent = state.storageReady
            ? state.directory
            : "NO STORAGE ACCESS";
    }

    function bridgeAvailable(method) {
        return (
            window.AndroidTFM &&
            typeof window.AndroidTFM[method] === "function"
        );
    }

    function parseResult(raw) {
        if (typeof raw !== "string") {
            throw new Error("Respons Android tidak valid");
        }

        return JSON.parse(raw);
    }

    function callBridge(method, ...args) {
        if (!bridgeAvailable(method)) {
            throw new Error(`Android bridge tidak menyediakan ${method}`);
        }

        return window.AndroidTFM[method](...args);
    }

    function refreshStorageStatus() {
        try {
            const info = parseResult(
                callBridge("getStorageStatus")
            );

            state.storageReady = info.hasAccess === true;
            state.storageWritable = info.canWrite === true;

            updateDirectoryDisplay();

            return info;
        } catch (error) {
            state.storageReady = false;
            state.storageWritable = false;

            updateDirectoryDisplay();

            return null;
        }
    }

    function showHelp() {
        print("TFM COMMAND REFERENCE", "success");
        print("--------------------------------");
        print("help       Show available commands");
        print("clear      Clear terminal output");
        print("cls        Clear terminal output");
        print("version    Show application version");
        print("platform   Show Android platform version");
        print("toast      Show Android notification message");
        print("--------------------------------");
        print("STORAGE COMMANDS", "success");
        print("askdir     Select storage directory");
        print("storage    Show storage access status");
        print("--------------------------------");
        print("DIRECTORY COMMANDS", "success");
        print("pwd        Show current directory");
        print("ls         List directory contents");
        print("dir        Alias for ls");
        print("cd PATH    Change directory");
        print("cd ..      Go to parent directory");
        print("cd /       Go to TFM root directory");
        print("--------------------------------");
    }

    function showVersion() {
        print(`${APP_NAME} ${APP_VERSION}`, "success");
        print("Text-based File Manager");
        print("Android Application");
    }

    function showPlatform() {
        try {
            const version = callBridge("getPlatformVersion");
            print(`Android version: ${version}`, "success");
        } catch (error) {
            print(`Platform error: ${error.message}`, "error");
        }
    }

    function showToast(args) {
        const message = args.join(" ").trim();

        if (!message) {
            print("Usage: toast <message>", "warning");
            return;
        }

        try {
            callBridge("showMessage", message);
            print("Message sent to Android.", "success");
        } catch (error) {
            print(`Toast error: ${error.message}`, "error");
        }
    }

    function requestDirectory() {
        try {
            print("Opening Android directory picker...");
            callBridge("requestDirectoryAccess");
        } catch (error) {
            print(
                `Gagal membuka pemilih direktori: ${error.message}`,
                "error"
            );
        }
    }

    function showStorageStatus() {
        const info = refreshStorageStatus();

        if (!info) {
            print("Gagal membaca status penyimpanan.", "error");
            return;
        }

        print("STORAGE STATUS", "success");
        print("--------------------------------");

        print(
            `Directory access : ${info.hasAccess ? "GRANTED" : "NOT GRANTED"}`,
            info.hasAccess ? "success" : "warning"
        );

        print(
            `Write permission : ${info.canWrite ? "GRANTED" : "NOT AVAILABLE"}`,
            info.canWrite ? "success" : "warning"
        );

        print(`System status    : ${info.status || "UNKNOWN"}`);
        print("--------------------------------");

        if (!info.hasAccess) {
            print("Gunakan 'askdir' untuk memilih direktori.");
        }
    }

    function updateWorkingDirectory() {
        const result = parseResult(
            callBridge("getWorkingDirectory")
        );

        if (!result.success) {
            throw new Error(result.message || "Gagal membaca direktori");
        }

        state.directory = result.path || "/";
        updateDirectoryDisplay();

        return state.directory;
    }

    function showWorkingDirectory() {
        if (!refreshStorageStatus()?.hasAccess) {
            print(
                "Direktori belum tersedia. Jalankan 'askdir' terlebih dahulu.",
                "warning"
            );
            return;
        }

        try {
            const path = updateWorkingDirectory();
            print(path, "success");
        } catch (error) {
            print(error.message, "error");
        }
    }

    function formatSize(bytes) {
        const size = Number(bytes);

        if (!Number.isFinite(size) || size < 0) {
            return "Unknown";
        }

        if (size < 1024) {
            return `${size} B`;
        }

        if (size < 1024 * 1024) {
            return `${(size / 1024).toFixed(1)} KB`;
        }

        if (size < 1024 * 1024 * 1024) {
            return `${(size / (1024 * 1024)).toFixed(1)} MB`;
        }

        return `${(size / (1024 * 1024 * 1024)).toFixed(2)} GB`;
    }

    function showDirectoryContents() {
        if (!refreshStorageStatus()?.hasAccess) {
            print("Jalankan 'askdir' terlebih dahulu.", "warning");
            return;
        }

        try {
            const result = parseResult(
                callBridge("listDirectory")
            );

            if (!result.success) {
                print(result.message || "Gagal membaca direktori.", "error");
                return;
            }

            state.directory = result.path || "/";
            updateDirectoryDisplay();

            print(`Directory: ${result.path}`, "success");
            print("--------------------------------");

            const entries = result.entries || [];

            if (entries.length === 0) {
                print("Direktori kosong.", "warning");
                return;
            }

            const directories = entries.filter(
                item => item.isDirectory
            );

            const files = entries.filter(
                item => !item.isDirectory
            );

            directories.sort((a, b) =>
                a.name.localeCompare(b.name)
            );

            files.sort((a, b) =>
                a.name.localeCompare(b.name)
            );

            for (const item of [...directories, ...files]) {
                const prefix = item.isDirectory ? "[DIR] " : "[FILE]";
                const suffix = item.isDirectory
                    ? ""
                    : `  ${formatSize(item.size)}`;

                print(`${prefix} ${item.name}${suffix}`);
            }

            print("--------------------------------");
            print(
                `${directories.length} folder(s), ${files.length} file(s)`
            );
        } catch (error) {
            print(
                `Gagal membaca direktori: ${error.message}`,
                "error"
            );
        }
    }

    function changeWorkingDirectory(args) {
        const target = args.join(" ").trim();

        if (!target) {
            print("Usage: cd <directory>", "warning");
            return;
        }

        if (!refreshStorageStatus()?.hasAccess) {
            print("Jalankan 'askdir' terlebih dahulu.", "warning");
            return;
        }

        try {
            const result = parseResult(
                callBridge("changeDirectory", target)
            );

            if (!result.success) {
                print(result.message || "Gagal berpindah direktori.", "error");
                return;
            }

            state.directory = result.path || "/";
            updateDirectoryDisplay();

            print(`Directory changed: ${state.directory}`, "success");
        } catch (error) {
            print(
                `Gagal berpindah direktori: ${error.message}`,
                "error"
            );
        }
    }

    function resetWorkingDirectory() {
        try {
            const result = parseResult(
                callBridge("resetDirectory")
            );

            if (!result.success) {
                print(result.message || "Gagal kembali ke root.", "error");
                return;
            }

            state.directory = result.path || "/";
            updateDirectoryDisplay();

            print("Kembali ke direktori utama TFM.", "success");
        } catch (error) {
            print(error.message, "error");
        }
    }

    function handleDirectoryResult(event) {
        const result = event.detail || {};

        if (result.success) {
            refreshStorageStatus();
            state.directory = "/";

            updateDirectoryDisplay();

            print(
                result.message || "Direktori berhasil dipilih.",
                "success"
            );

            print("Storage access is ready.");
            print("Gunakan 'ls' untuk melihat isi direktori.");
        } else {
            print(
                result.message || "Pemilihan direktori gagal.",
                result.status === "CANCELLED" ? "warning" : "error"
            );
        }

        setStatus("IDLE");
    }

    function normalizeCommand(raw) {
        const value = raw.trim();

        if (!value) {
            return null;
        }

        const parts = value.match(/(?:[^\s"]+|"[^"]*")+/g) || [];

        return {
            name: parts[0].toLowerCase(),
            args: parts.slice(1).map(arg => {
                if (
                    arg.startsWith('"') &&
                    arg.endsWith('"')
                ) {
                    return arg.slice(1, -1);
                }

                return arg;
            }),
            original: value
        };
    }

    function executeCommand(raw) {
        const command = normalizeCommand(raw);

        if (!command) {
            return;
        }

        printCommand(command.original);

        state.history.push(command.original);
        state.historyIndex = state.history.length;

        setStatus("RUNNING");

        try {
            switch (command.name) {
                case "help":
                    showHelp();
                    break;

                case "clear":
                case "cls":
                    clearTerminal();
                    break;

                case "version":
                    showVersion();
                    break;

                case "platform":
                    showPlatform();
                    break;

                case "toast":
                    showToast(command.args);
                    break;

                case "askdir":
                    requestDirectory();
                    break;

                case "storage":
                    showStorageStatus();
                    break;

                case "pwd":
                    showWorkingDirectory();
                    break;

                case "ls":
                case "dir":
                    showDirectoryContents();
                    break;

                case "cd":
                    if (command.args.length === 0) {
                        print("Usage: cd <directory>", "warning");
                    } else if (command.args[0] === "/") {
                        resetWorkingDirectory();
                    } else {
                        changeWorkingDirectory(command.args);
                    }
                    break;

                default:
                    print(
                        `Perintah tidak dikenal: ${command.name}`,
                        "error"
                    );
                    print("Ketik 'help' untuk melihat perintah.");
                    break;
            }
        } catch (error) {
            print(`Terjadi kesalahan: ${error.message}`, "error");
            console.error("TFM command error:", error);
        } finally {
            if (command.name !== "askdir") {
                setStatus("IDLE");
            }

            scrollToBottom();
        }
    }

    function handleEnter() {
        const command = input.value;

        if (!command.trim()) {
            return;
        }

        input.value = "";
        executeCommand(command);
    }

    function handleHistory(event) {
        if (event.key === "ArrowUp") {
            event.preventDefault();

            if (state.history.length === 0) {
                return;
            }

            state.historyIndex = Math.max(
                0,
                state.historyIndex - 1
            );

            input.value = state.history[state.historyIndex];
        }

        if (event.key === "ArrowDown") {
            event.preventDefault();

            if (state.history.length === 0) {
                return;
            }

            state.historyIndex = Math.min(
                state.history.length,
                state.historyIndex + 1
            );

            input.value =
                state.historyIndex === state.history.length
                    ? ""
                    : state.history[state.historyIndex];
        }
    }

    input.addEventListener("keydown", event => {
        if (event.key === "Enter") {
            event.preventDefault();
            handleEnter();
            return;
        }

        handleHistory(event);
    });

    terminal.addEventListener("click", event => {
        if (event.target !== input) {
            input.focus();
        }
    });

    window.addEventListener(
        "tfm-directory-result",
        handleDirectoryResult
    );

    window.addEventListener("resize", scrollToBottom);

    const storageInfo = refreshStorageStatus();

    if (storageInfo?.hasAccess) {
        try {
            updateWorkingDirectory();
            print("Saved storage access detected.", "success");
        } catch (error) {
            print("Storage access needs to be checked.", "warning");
        }
    } else {
        print("Storage access has not been configured.");
        print("Use 'askdir' to select a directory.");
    }

    print("Terminal initialized.", "success");
    print("System ready.");
    print("Type 'help' to continue.");

    setStatus("IDLE");

})();
