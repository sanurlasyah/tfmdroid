
"use strict";

(() => {
    const input = document.getElementById("command-input");
    const output = document.getElementById("terminal-output");
    const currentDirectory = document.getElementById("current-directory");
    const footerState = document.getElementById("footer-state");
    const systemStatus = document.getElementById("system-status");

    if (!input || !output || !currentDirectory) {
        console.error("TFM Archive Commands: Required elements missing.");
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

        if (systemStatus) {
            systemStatus.textContent =
                value === "IDLE" ? "READY" : value;
        }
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

    function checkStorageAccess() {
        const info = parseResult(
            callBridge("getStorageStatus")
        );

        if (!info.hasAccess) {
            throw new Error(
                "Akses direktori belum tersedia. Jalankan askdir terlebih dahulu."
            );
        }

        if (!info.canWrite) {
            throw new Error(
                "Direktori hanya dapat dibaca. Izin tulis tidak tersedia."
            );
        }

        return info;
    }

    function resolvePath(path) {
        const value = String(path || "").trim();

        if (!value) {
            throw new Error("Path tidak boleh kosong.");
        }

        const absolute = value.startsWith("/");
        const current = currentDirectory.textContent
            .replace(/\\/g, "/")
            .split("/")
            .filter(Boolean);

        const segments = absolute ? [] : current;

        const incoming = value
            .replace(/\\/g, "/")
            .split("/")
            .filter(Boolean);

        for (const segment of incoming) {
            if (segment === ".") {
                continue;
            }

            if (segment === "..") {
                if (segments.length === 0) {
                    throw new Error(
                        "Tidak dapat keluar dari direktori utama TFM."
                    );
                }

                segments.pop();
                continue;
            }

            if (
                segment.includes("\u0000") ||
                segment === "." ||
                segment === ".."
            ) {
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

        return segments.join("/");
    }

    function showResult(result) {
        if (!result) {
            print("Operasi tidak memberikan hasil.", "error");
            return;
        }

        if (result.success) {
            print(
                result.message || "Operasi berhasil.",
                "success"
            );

            if (result.path) {
                print(`Path: /${result.path}`);
            }

            if (result.destination) {
                print(`Destination: /${result.destination}`);
            }

            if (Number.isFinite(Number(result.entries))) {
                print(`Jumlah item: ${result.entries}`);
            }

            if (Number.isFinite(Number(result.extractedBytes))) {
                print(
                    `Ukuran hasil ekstraksi: ${result.extractedBytes} bytes`
                );
            }

        } else {
            print(
                result.message || "Operasi gagal.",
                "error"
            );
        }
    }

    function executeArchiveCommand(command, args) {
        if (args.length !== 2) {
            if (command === "zip") {
                print(
                    'Usage: zip "source-path" "archive-name.zip"',
                    "warning"
                );
            } else {
                print(
                    'Usage: unzip "archive.zip" "destination-folder"',
                    "warning"
                );
            }

            return;
        }

        try {
            checkStorageAccess();

            const firstPath = resolvePath(args[0]);
            const secondPath = resolvePath(args[1]);

            let rawResult;

            if (command === "zip") {
                if (!args[1].toLowerCase().endsWith(".zip")) {
                    throw new Error(
                        "Nama arsip harus menggunakan ekstensi .zip."
                    );
                }

                print("Membuat arsip ZIP...");
                rawResult = callBridge(
                    "createZip",
                    firstPath,
                    secondPath
                );

            } else {
                if (!args[0].toLowerCase().endsWith(".zip")) {
                    throw new Error(
                        "File sumber harus memiliki ekstensi .zip."
                    );
                }

                print("Mengekstrak arsip ZIP...");
                rawResult = callBridge(
                    "extractZip",
                    firstPath,
                    secondPath
                );
            }

            showResult(parseResult(rawResult));

        } catch (error) {
            print(error.message || "Operasi arsip gagal.", "error");
        }
    }

    function handleCommand(raw) {
        const parts = parseCommand(raw);

        if (parts.length === 0) {
            return false;
        }

        const command = parts[0].toLowerCase();

        if (command !== "zip" && command !== "unzip") {
            return false;
        }

        printCommand(raw);
        executeArchiveCommand(command, parts.slice(1));

        return true;
    }

    input.addEventListener(
        "keydown",
        event => {
            if (event.key !== "Enter") {
                return;
            }

            const raw = input.value.trim();

            if (!raw) {
                return;
            }

            const command = parseCommand(raw)[0]?.toLowerCase();

            if (command !== "zip" && command !== "unzip") {
                return;
            }

            event.preventDefault();
            event.stopImmediatePropagation();

            input.value = "";

            setStatus("RUNNING");

            try {
                handleCommand(raw);
            } finally {
                setStatus("IDLE");
            }
        },
        true
    );

    console.log("TFM Archive Commands initialized.");
})();
