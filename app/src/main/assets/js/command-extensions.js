
"use strict";

(() => {
    const input = document.getElementById("command-input");
    const output = document.getElementById("terminal-output");
    const currentDirectory = document.getElementById("current-directory");
    const footerState = document.getElementById("footer-state");

    if (!input || !output || !currentDirectory) {
        console.error("TFM Command Extensions: Required elements missing.");
        return;
    }

    function print(message, type = "normal") {
        const line = document.createElement("div");
        line.className = "output-line";

        if (type === "success") {
            line.classList.add("output-success");
        } else if (type === "error") {
            line.classList.add("output-error");
        } else if (type === "warning") {
            line.classList.add("output-warning");
        }

        line.textContent = String(message);
        output.appendChild(line);
        output.scrollTop = output.scrollHeight;
    }

    function printCommand(command) {
        const line = document.createElement("div");
        line.className = "command-history";
        line.textContent = `TFM $ ${command}`;
        output.appendChild(line);
        output.scrollTop = output.scrollHeight;
    }

    function setStatus(value) {
        if (footerState) {
            footerState.textContent = value;
        }

        const systemStatus = document.getElementById("system-status");

        if (systemStatus) {
            systemStatus.textContent =
                value === "IDLE" ? "READY" : value;
        }
    }

    function bridgeAvailable(method) {
        return (
            window.AndroidTFM &&
            typeof window.AndroidTFM[method] === "function"
        );
    }

    function callBridge(method, ...args) {
        if (!bridgeAvailable(method)) {
            throw new Error(
                `Android bridge tidak menyediakan ${method}`
            );
        }

        return window.AndroidTFM[method](...args);
    }

    function parseResult(raw) {
        if (typeof raw !== "string") {
            throw new Error("Respons Android tidak valid.");
        }

        return JSON.parse(raw);
    }

    function parseCommand(raw) {
        const parts = raw.match(/(?:[^\s"]+|"[^"]*")+/g) || [];

        return parts.map(part => {
            if (
                part.startsWith('"') &&
                part.endsWith('"')
            ) {
                return part.slice(1, -1);
            }

            return part;
        });
    }

    function checkStorageAccess(requireWrite = false) {
        const info = parseResult(
            callBridge("getStorageStatus")
        );

        if (!info.hasAccess) {
            throw new Error(
                "Akses direktori belum tersedia. Jalankan askdir terlebih dahulu."
            );
        }

        if (requireWrite && !info.canWrite) {
            throw new Error(
                "Direktori hanya dapat dibaca. Izin tulis tidak tersedia."
            );
        }

        return info;
    }

    function validateProtectedPath(path) {
        const current = currentDirectory.textContent
            .replace(/\\/g, "/")
            .split("/")
            .filter(Boolean);

        const incoming = String(path)
            .replace(/\\/g, "/")
            .split("/")
            .filter(Boolean);

        const segments = path.startsWith("/")
            ? []
            : current.slice();

        for (const segment of incoming) {
            if (segment === ".") continue;

            if (segment === "..") {
                if (segments.length === 0) {
                    throw new Error(
                        "Tidak dapat keluar dari direktori utama TFM."
                    );
                }

                segments.pop();
                continue;
            }

            if (segment.includes("\u0000")) {
                throw new Error("Path tidak valid.");
            }

            segments.push(segment);
        }

        if (
            segments.some(
                segment => segment.toLowerCase() === "android"
            )
        ) {
            throw new Error(
                "Perintah tidak tersedia untuk data sistem"
            );
        }
    }

    function formatHelp() {
        const sections = [
            {
                title: "GENERAL COMMANDS",
                commands: [
                    "help                  Show available commands",
                    "clear                 Clear terminal output",
                    "cls                   Alias for clear",
                    "version               Show application version",
                    "platform              Show Android version",
                    "toast <message>       Show Android notification"
                ]
            },
            {
                title: "STORAGE COMMANDS",
                commands: [
                    "askdir                Select storage directory",
                    "storage               Show storage access status"
                ]
            },
            {
                title: "DIRECTORY COMMANDS",
                commands: [
                    "pwd                   Show current directory",
                    "ls                    List directory contents",
                    "dir                   Alias for ls",
                    "cd <path>             Change directory",
                    "cd ..                 Go to parent directory",
                    "cd /                  Return to TFM root",
                    "mkdir <name>          Create directory",
                    "touch <name>          Create empty file"
                ]
            },
            {
                title: "SEARCH AND INSPECTOR",
                commands: [
                    "find <name>           Search files and folders",
                    "inspect <path>        Inspect file metadata"
                ]
            },
            {
                title: "FILE OPERATIONS",
                commands: [
                    "copy <src> <dest>     Copy file or folder",
                    "cp <src> <dest>       Alias for copy",
                    "move <src> <dest>     Move file or folder",
                    "mv <src> <dest>       Alias for move",
                    "rename <path> <name>  Rename file or folder",
                    "rm <path>             Move item to TFM Trash",
                    "delete <path>         Alias for rm"
                ]
            },
            {
                title: "TEXT EDITOR",
                commands: [
                    'edit <path>           Open text file editor',
                    "Ctrl + S              Save current text file",
                    "SAVE                  Save editor content",
                    "CLOSE                 Close text editor"
                ]
            },
            {
                title: "ARCHIVE COMMANDS",
                commands: [
                    'zip <source> <file.zip>   Create ZIP archive',
                    'unzip <file.zip> <dest>   Extract ZIP archive'
                ]
            },
            {
                title: "TRASH COMMANDS",
                commands: [
                    "trash                 List deleted items",
                    "restore <id>          Restore deleted item",
                    "permanent-delete <id> Permanently delete item",
                    "y                     Confirm operation",
                    "n                     Cancel operation"
                ]
            }
        ];

        print("TFM COMMAND REFERENCE", "success");
        print("================================");

        for (const section of sections) {
            print(section.title, "success");
            print("--------------------------------");

            for (const command of section.commands) {
                print(command);
            }

            print("--------------------------------");
        }

        print("PATH RULES", "success");
        print('Use quotation marks for paths containing spaces.');
        print('Example: mkdir "Folder Baru"');
        print('Example: edit "catatan.txt"');
        print('Example: zip "Folder Foto" "foto.zip"');
        print('Example: unzip "foto.zip" "Hasil Ekstrak"');
        print("================================");
    }

    function executeCreateCommand(command, path) {
        if (!path || !path.trim()) {
            print(
                `Usage: ${command} <name-or-path>`,
                "warning"
            );
            return;
        }

        try {
            checkStorageAccess(true);
            validateProtectedPath(path);

            const method = command === "mkdir"
                ? "makeDirectory"
                : "createEmptyFile";

            const result = parseResult(
                callBridge(method, path)
            );

            if (!result.success) {
                print(
                    result.message || "Operasi gagal.",
                    "error"
                );
                return;
            }

            print(
                result.message || "Operasi berhasil.",
                "success"
            );

        } catch (error) {
            print(error.message, "error");
        }
    }

    function executeExtension(raw) {
        const parts = parseCommand(raw);

        if (parts.length === 0) {
            return false;
        }

        const command = parts[0].toLowerCase();
        const args = parts.slice(1);

        if (command === "help") {
            if (args.length !== 0) {
                print("Usage: help", "warning");
                return true;
            }

            printCommand(raw);
            formatHelp();
            return true;
        }

        if (command === "mkdir" || command === "touch") {
            printCommand(raw);

            if (args.length !== 1) {
                print(
                    `Usage: ${command} <name-or-path>`,
                    "warning"
                );
                return true;
            }

            executeCreateCommand(command, args[0]);
            return true;
        }

        return false;
    }

    input.addEventListener(
        "keydown",
        event => {
            if (event.key !== "Enter") {
                return;
            }

            const raw = input.value.trim();

            if (!raw) return;

            const command = parseCommand(raw)[0]?.toLowerCase();

            if (
                command !== "help" &&
                command !== "mkdir" &&
                command !== "touch"
            ) {
                return;
            }

            event.preventDefault();
            event.stopImmediatePropagation();

            input.value = "";

            setStatus("RUNNING");

            try {
                executeExtension(raw);
            } finally {
                setStatus("IDLE");
            }
        },
        true
    );

    console.log("TFM Command Extensions initialized.");
})();
