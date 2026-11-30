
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
        storageWritable: false,
        pendingConfirmation: null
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
        if (footerState) {
            footerState.textContent = status;
        }

        if (systemStatus) {
            systemStatus.textContent =
                status === "IDLE" ? "READY" : status;
        }
    }

    function clearTerminal() {
        output.replaceChildren();
        scrollToBottom();
    }

    function showHelp() {
        print("TFM COMMAND REFERENCE", "success");
        print("--------------------------------");
        print("help                  Show available commands");
        print("clear                 Clear terminal output");
        print("cls                   Alias for clear");
        print("version               Show application version");
        print("platform              Show Android platform version");
        print("toast <message>       Show Android notification");
        print("--------------------------------");
        print("STORAGE COMMANDS", "success");
        print("askdir                Select storage directory");
        print("storage               Show storage access status");
        print("--------------------------------");
        print("DIRECTORY COMMANDS", "success");
        print("pwd                   Show current directory");
        print("ls                    List directory contents");
        print("dir                   Alias for ls");
        print("cd <path>             Change directory");
        print("cd ..                 Go to parent directory");
        print("cd /                  Go to TFM root directory");
        print("--------------------------------");
        print("SEARCH AND INSPECTOR", "success");
        print('find <name>           Search files and folders');
        print('inspect <path>        Inspect file or folder metadata');
        print("--------------------------------");
        print("FILE OPERATIONS", "success");
        print("copy <source> <dest>  Copy file or folder");
        print("cp <source> <dest>    Alias for copy");
        print("move <source> <dest>  Move file or folder");
        print("mv <source> <dest>    Alias for move");
        print("rename <path> <name>  Rename file or folder");
        print("mkdir <name>          Create directory");
        print("touch <name>          Create empty file");
        print("rm <path>             Move item to TFM Trash");
        print("delete <path>         Alias for rm");
        print("--------------------------------");
        print("TRASH COMMANDS", "success");
        print("trash                 List deleted items");
        print("restore <id>          Restore an item");
        print("permanent-delete <id> Permanently delete an item");
        print("y / n                 Confirm or cancel deletion");
        print("--------------------------------");
        print("Path dengan spasi harus memakai tanda kutip.");
        print('Contoh: find "foto liburan"');
        print('Contoh: inspect "laporan.txt"');
        print("--------------------------------");
    }

    function setDirectory(path) {
        state.directory = path || "/";
        updateDirectoryDisplay();
    }

    function updateDirectoryDisplay() {
        if (!currentDirectory) return;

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
            throw new Error(
                `Android bridge tidak menyediakan ${method}`
            );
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

        } catch (_error) {
            state.storageReady = false;
            state.storageWritable = false;

            updateDirectoryDisplay();

            return null;
        }
    }

    function requireReadableStorage() {
        const info = refreshStorageStatus();

        if (!info || !info.hasAccess) {
            print(
                "Akses direktori belum tersedia. Jalankan 'askdir' terlebih dahulu.",
                "warning"
            );
            return false;
        }

        return true;
    }

    function requireWritableStorage() {
        const info = refreshStorageStatus();

        if (!info || !info.hasAccess) {
            print(
                "Akses direktori belum tersedia. Jalankan 'askdir' terlebih dahulu.",
                "warning"
            );
            return false;
        }

        if (!info.canWrite) {
            print(
                "Direktori hanya dapat dibaca. Izin tulis tidak tersedia.",
                "warning"
            );
            return false;
        }

        return true;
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
            `Directory access : ${info.hasAccess ? "GRANTED" : "NOT GRANTED"}`
        );
        print(
            `Write permission : ${info.canWrite ? "GRANTED" : "NOT AVAILABLE"}`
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
            throw new Error(
                result.message || "Gagal membaca direktori"
            );
        }

        setDirectory(result.path);
        return state.directory;
    }

    function showWorkingDirectory() {
        if (!requireReadableStorage()) return;

        try {
            print(updateWorkingDirectory(), "success");

        } catch (error) {
            print(error.message, "error");
        }
    }

    function formatSize(bytes) {
        const size = Number(bytes);

        if (!Number.isFinite(size) || size < 0) {
            return "Unknown";
        }

        if (size < 1024) return `${size} B`;

        if (size < 1024 * 1024) {
            return `${(size / 1024).toFixed(1)} KB`;
        }

        if (size < 1024 * 1024 * 1024) {
            return `${(size / (1024 * 1024)).toFixed(1)} MB`;
        }

        return `${(size / (1024 * 1024 * 1024)).toFixed(2)} GB`;
    }

    function showDirectoryContents() {
        if (!requireReadableStorage()) return;

        try {
            const result = parseResult(
                callBridge("listDirectory")
            );

            if (!result.success) {
                print(
                    result.message || "Gagal membaca direktori.",
                    "error"
                );
                return;
            }

            setDirectory(result.path);

            print(`Directory: ${result.path}`, "success");
            print("--------------------------------");

            const entries = (result.entries || []).filter(
                item => item.name !== ".TFM_Trash"
            );

            if (entries.length === 0) {
                print("Direktori kosong.", "warning");
                return;
            }

            const directories = entries
                .filter(item => item.isDirectory)
                .sort((a, b) => a.name.localeCompare(b.name));

            const files = entries
                .filter(item => !item.isDirectory)
                .sort((a, b) => a.name.localeCompare(b.name));

            for (const item of [...directories, ...files]) {
                const prefix = item.isDirectory ? "[DIR]" : "[FILE]";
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

        if (!requireReadableStorage()) return;

        try {
            const result = parseResult(
                callBridge("changeDirectory", target)
            );

            if (!result.success) {
                print(
                    result.message || "Gagal berpindah direktori.",
                    "error"
                );
                return;
            }

            setDirectory(result.path);
            print(`Directory changed: ${state.directory}`, "success");

        } catch (error) {
            print(error.message, "error");
        }
    }

    function resetWorkingDirectory() {
        if (!requireReadableStorage()) return;

        try {
            const result = parseResult(
                callBridge("resetDirectory")
            );

            if (!result.success) {
                print(
                    result.message || "Gagal kembali ke root.",
                    "error"
                );
                return;
            }

            setDirectory(result.path);
            print("Kembali ke direktori utama TFM.", "success");

        } catch (error) {
            print(error.message, "error");
        }
    }

    function resolvePathFromCurrent(path) {
        const value = String(path || "").trim();

        if (!value) {
            throw new Error("Path tidak boleh kosong");
        }

        const absolute = value.startsWith("/");
        const segments = absolute
            ? []
            : state.directory.split("/").filter(Boolean);

        const incoming = value
            .replace(/\\/g, "/")
            .split("/")
            .filter(Boolean);

        for (const segment of incoming) {
            if (segment === ".") continue;

            if (segment === "..") {
                if (segments.length === 0) {
                    throw new Error(
                        "Tidak dapat keluar dari direktori utama TFM"
                    );
                }

                segments.pop();
                continue;
            }

            if (segment.includes("\u0000")) {
                throw new Error("Path tidak valid");
            }

            segments.push(segment);
        }

        return segments.join("/");
    }

    function callFileOperation(method, ...args) {
        if (!requireWritableStorage()) return null;

        try {
            return parseResult(
                callBridge(method, ...args)
            );

        } catch (error) {
            return {
                success: false,
                status: "FAILED",
                message: error.message
            };
        }
    }

    function showOperationResult(result) {
        if (!result) return;

        if (result.success) {
            print(result.message || "Operasi berhasil.", "success");
        } else if (result.status === "PARTIAL") {
            print(
                `OPERASI SEBAGIAN: ${result.message}`,
                "warning"
            );
        } else {
            print(
                result.message || "Operasi gagal.",
                "error"
            );
        }
    }

    function operateCopy(args) {
        if (args.length !== 2) {
            print(
                'Usage: copy "source" "destination-folder"',
                "warning"
            );
            return;
        }

        try {
            const result = callFileOperation(
                "copyFile",
                resolvePathFromCurrent(args[0]),
                resolvePathFromCurrent(args[1])
            );

            showOperationResult(result);

        } catch (error) {
            print(error.message, "error");
        }
    }

    function operateMove(args) {
        if (args.length !== 2) {
            print(
                'Usage: move "source" "destination-folder"',
                "warning"
            );
            return;
        }

        try {
            const result = callFileOperation(
                "moveFile",
                resolvePathFromCurrent(args[0]),
                resolvePathFromCurrent(args[1])
            );

            showOperationResult(result);

        } catch (error) {
            print(error.message, "error");
        }
    }

    function operateRename(args) {
        if (args.length !== 2) {
            print(
                'Usage: rename "path" "new-name"',
                "warning"
            );
            return;
        }

        try {
            const result = callFileOperation(
                "renameFile",
                resolvePathFromCurrent(args[0]),
                args[1]
            );

            showOperationResult(result);

        } catch (error) {
            print(error.message, "error");
        }
    }

    function operateDelete(args) {
        if (args.length !== 1) {
            print('Usage: rm "path"', "warning");
            return;
        }

        try {
            const result = callFileOperation(
                "deleteFile",
                resolvePathFromCurrent(args[0])
            );

            showOperationResult(result);

            if (result?.status === "PARTIAL" && result.trashId) {
                print(`Trash ID: ${result.trashId}`, "warning");
            }

        } catch (error) {
            print(error.message, "error");
        }
    }

    function showTrash() {
        const result = callFileOperation("listTrash");

        if (!result) return;

        if (!result.success) {
            showOperationResult(result);
            return;
        }

        const entries = result.entries || [];

        print("TFM TRASH", "success");
        print("--------------------------------");

        if (entries.length === 0) {
            print("Trash kosong.", "warning");
            return;
        }

        for (const item of entries) {
            print(`[${item.id}] ${item.originalName}`);

            print(
                `  Type: ${item.isDirectory ? "Folder" : "File"}`
            );

            print(
                `  Original location: /${item.originalParent || ""}`
            );
        }

        print("--------------------------------");
        print(`${entries.length} item(s)`);
    }

    function restoreTrash(args) {
        if (args.length !== 1) {
            print("Usage: restore <trash-id>", "warning");
            return;
        }

        showOperationResult(
            callFileOperation("restoreTrash", args[0])
        );
    }

    function requestPermanentDelete(args) {
        if (args.length !== 1) {
            print("Usage: permanent-delete <trash-id>", "warning");
            return;
        }

        if (!requireWritableStorage()) return;

        state.pendingConfirmation = {
            type: "PERMANENT_DELETE",
            trashId: args[0]
        };

        print(
            `PERINGATAN: Item ${args[0]} akan dihapus permanen.`,
            "warning"
        );

        print(
            "Tindakan ini tidak dapat dibatalkan.",
            "warning"
        );

        print(
            "Ketik 'y' untuk melanjutkan atau 'n' untuk membatalkan.",
            "warning"
        );
    }

    function handleConfirmation(raw) {
        if (!state.pendingConfirmation) return false;

        const answer = raw.trim().toLowerCase();
        const pending = state.pendingConfirmation;

        if (answer === "y" || answer === "yes") {
            printCommand(raw);
            state.pendingConfirmation = null;

            if (pending.type === "PERMANENT_DELETE") {
                showOperationResult(
                    callFileOperation(
                        "permanentDeleteTrash",
                        pending.trashId
                    )
                );
            }

            return true;
        }

        if (answer === "n" || answer === "no") {
            printCommand(raw);
            state.pendingConfirmation = null;
            print("Penghapusan permanen dibatalkan.", "success");
            return true;
        }

        state.pendingConfirmation = null;

        print(
            "Konfirmasi tidak valid. Tindakan dibatalkan.",
            "warning"
        );

        return false;
    }

    function searchFiles(args) {
        const query = args.join(" ").trim();

        if (!query) {
            print('Usage: find "nama file atau folder"', "warning");
            return;
        }

        if (!requireReadableStorage()) return;

        try {
            const startPath = resolvePathFromCurrent(".");

            print(`Searching for: ${query}`, "success");
            print(`Starting directory: /${startPath}`);
            print("Pencarian sedang berjalan...");

            const result = parseResult(
                callBridge("searchFiles", query, startPath)
            );

            if (!result.success) {
                print(
                    result.message || "Pencarian gagal.",
                    "error"
                );
                return;
            }

            const entries = result.results || [];

            print("--------------------------------");

            if (entries.length === 0) {
                print("Tidak ada hasil yang cocok.", "warning");
            }

            for (const item of entries) {
                const type = item.isDirectory ? "[DIR]" : "[FILE]";
                const size = item.isDirectory
                    ? ""
                    : `  ${formatSize(item.size)}`;

                print(`${type} ${item.name}${size}`);
                print(`  Path: /${item.path}`);
            }

            print("--------------------------------");
            print(`Hasil ditemukan : ${result.totalResults}`);
            print(`Item diperiksa  : ${result.scannedItems}`);
            print(`Folder dilewati : ${result.skippedDirectories}`);

            if (result.truncated) {
                print(
                    "Hasil dibatasi hingga 200 item. Persempit pencarian.",
                    "warning"
                );
            } else {
                print("Pencarian selesai.", "success");
            }

        } catch (error) {
            print(`Pencarian gagal: ${error.message}`, "error");
        }
    }

    function inspectFile(args) {
        if (args.length !== 1) {
            print('Usage: inspect "path"', "warning");
            return;
        }

        if (!requireReadableStorage()) return;

        try {
            const path = resolvePathFromCurrent(args[0]);

            const result = parseResult(
                callBridge("inspectFile", path)
            );

            if (!result.success) {
                print(
                    result.message || "Pemeriksaan gagal.",
                    "error"
                );
                return;
            }

            print("FILE INSPECTOR", "success");
            print("--------------------------------");
            print(`Name           : ${result.name}`);
            print(`Path           : /${result.path}`);
            print(
                `Type           : ${
                    result.isDirectory ? "Directory" : "File"
                }`
            );
            print(`Size           : ${formatSize(result.size)}`);
            print(`MIME type      : ${result.mimeType || "Unknown"}`);

            const modified = Number(result.lastModified);

            print(
                `Last modified  : ${
                    modified > 0
                        ? new Date(modified).toLocaleString()
                        : "Unknown"
                }`
            );

            print(`Readable       : ${result.canRead ? "Yes" : "No"}`);
            print(`Writable       : ${result.canWrite ? "Yes" : "No"}`);

            print("--------------------------------");

            if (result.previewAvailable) {
                print("TEXT PREVIEW", "success");
                print("--------------------------------");

                const preview = String(result.preview || "");
                const lines = preview.split(/\r?\n/);

                for (const line of lines) {
                    print(line);
                }

                if (result.previewTruncated) {
                    print(
                        "Pratinjau terpotong karena batas karakter.",
                        "warning"
                    );
                }

            } else if (result.previewMessage) {
                print(result.previewMessage, "warning");
            }

            print("--------------------------------");
            print("Inspector selesai.", "success");

        } catch (error) {
            print(
                `Inspector gagal: ${error.message}`,
                "error"
            );
        }
    }

    function handleDirectoryResult(event) {
        const result = event.detail || {};

        if (result.success) {
            refreshStorageStatus();
            setDirectory("/");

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

        if (!value) return null;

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

        if (!command) return;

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
                    } else if (
                        command.args.length === 1 &&
                        command.args[0] === "/"
                    ) {
                        resetWorkingDirectory();
                    } else {
                        changeWorkingDirectory(command.args);
                    }
                    break;

                case "find":
                    searchFiles(command.args);
                    break;

                case "inspect":
                    inspectFile(command.args);
                    break;

                case "copy":
                case "cp":
                    operateCopy(command.args);
                    break;

                case "move":
                case "mv":
                    operateMove(command.args);
                    break;

                case "rename":
                    operateRename(command.args);
                    break;

                case "rm":
                case "delete":
                    operateDelete(command.args);
                    break;

                case "trash":
                    if (command.args.length !== 0) {
                        print("Usage: trash", "warning");
                    } else {
                        showTrash();
                    }
                    break;

                case "restore":
                    restoreTrash(command.args);
                    break;

                case "permanent-delete":
                    requestPermanentDelete(command.args);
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

        if (!command.trim()) return;

        input.value = "";

        if (handleConfirmation(command)) return;

        executeCommand(command);
    }

    function handleHistory(event) {
        if (event.key === "ArrowUp") {
            event.preventDefault();

            if (state.history.length === 0) return;

            state.historyIndex = Math.max(
                0,
                state.historyIndex - 1
            );

            input.value = state.history[state.historyIndex];
        }

        if (event.key === "ArrowDown") {
            event.preventDefault();

            if (state.history.length === 0) return;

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
        } catch (_error) {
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
