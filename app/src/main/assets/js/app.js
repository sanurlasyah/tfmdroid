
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
        busy: false,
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

    function parseStorageStatus() {
        if (
            !window.AndroidTFM ||
            typeof window.AndroidTFM.getStorageStatus !== "function"
        ) {
            throw new Error("Android bridge tidak tersedia");
        }

        const raw = window.AndroidTFM.getStorageStatus();
        return JSON.parse(raw);
    }

    function refreshStorageStatus() {
        try {
            const info = parseStorageStatus();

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
        print("pwd        Show current working directory");
        print("--------------------------------");
        print("More commands will be added as modules are implemented.");
    }

    function showVersion() {
        print(`${APP_NAME} ${APP_VERSION}`, "success");
        print("Text-based File Manager");
        print("Android Application");
    }

    function showPlatform() {
        if (
            !window.AndroidTFM ||
            typeof window.AndroidTFM.getPlatformVersion !== "function"
        ) {
            print("Android bridge is unavailable.", "error");
            return;
        }

        try {
            const version = window.AndroidTFM.getPlatformVersion();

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

        if (
            !window.AndroidTFM ||
            typeof window.AndroidTFM.showMessage !== "function"
        ) {
            print("Android bridge is unavailable.", "error");
            return;
        }

        try {
            window.AndroidTFM.showMessage(message);
            print("Message sent to Android.", "success");
        } catch (error) {
            print(`Toast error: ${error.message}`, "error");
        }
    }

    function requestDirectory() {
        if (
            !window.AndroidTFM ||
            typeof window.AndroidTFM.requestDirectoryAccess !== "function"
        ) {
            print("Android storage bridge is unavailable.", "error");
            return;
        }

        try {
            print("Opening Android directory picker...");
            window.AndroidTFM.requestDirectoryAccess();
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

        if (info.hasAccess) {
            print("Directory access : GRANTED", "success");
        } else {
            print("Directory access : NOT GRANTED", "warning");
        }

        if (info.canWrite) {
            print("Write permission : GRANTED", "success");
        } else {
            print("Write permission : NOT AVAILABLE", "warning");
        }

        print(`System status    : ${info.status || "UNKNOWN"}`);

        print("--------------------------------");

        if (!info.hasAccess) {
            print("Gunakan 'askdir' untuk memilih direktori.");
        }
    }

    function showWorkingDirectory() {
        refreshStorageStatus();

        if (!state.storageReady) {
            print(
                "Direktori kerja belum tersedia. Jalankan 'askdir' terlebih dahulu.",
                "warning"
            );
            return;
        }

        print("/", "success");
        print("Current location: SAF selected directory");
    }

    function handleDirectoryResult(event) {
        const result = event.detail || {};

        if (result.success) {
            refreshStorageStatus();

            print(
                result.message || "Direktori berhasil dipilih.",
                "success"
            );

            print("Storage access is ready.");
            print("Gunakan 'storage' untuk melihat status izin.");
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

                default:
                    print(
                        `Perintah tidak dikenal: ${command.name}`,
                        "error"
                    );
                    print("Ketik 'help' untuk melihat perintah.");
                    break;
            }
        } catch (error) {
            print(
                `Terjadi kesalahan: ${error.message}`,
                "error"
            );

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

    refreshStorageStatus();
    updateDirectoryDisplay();

    print("Terminal initialized.", "success");
    print("System ready.");
    print("Type 'help' to continue.");

    if (state.storageReady) {
        print("Saved storage access detected.", "success");
    } else {
        print("Storage access has not been configured.");
        print("Use 'askdir' to select a directory.");
    }

    setStatus("IDLE");

})();
