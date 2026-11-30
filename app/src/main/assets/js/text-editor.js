
"use strict";

(() => {
    const panel = document.getElementById("text-editor-panel");
    const textarea = document.getElementById("editor-textarea");
    const fileName = document.getElementById("editor-file-name");
    const status = document.getElementById("editor-status");
    const fileSize = document.getElementById("editor-file-size");

    const saveButton = document.getElementById("editor-save-button");
    const closeButton = document.getElementById("editor-close-button");

    const commandInput = document.getElementById("command-input");
    const terminalOutput = document.getElementById("terminal-output");
    const currentDirectory = document.getElementById("current-directory");

    if (
        !panel ||
        !textarea ||
        !fileName ||
        !status ||
        !fileSize ||
        !saveButton ||
        !closeButton ||
        !commandInput ||
        !terminalOutput ||
        !currentDirectory
    ) {
        console.error("TFM Text Editor: Required elements are missing.");
        return;
    }

    const state = {
        opened: false,
        path: "",
        name: "",
        originalContent: "",
        dirty: false,
        saving: false,
        editable: false
    };

    const MAX_FILE_SIZE = 1024 * 1024;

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

        terminalOutput.appendChild(line);
        terminalOutput.scrollTop = terminalOutput.scrollHeight;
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
            throw new Error("Respons Android tidak valid");
        }

        return JSON.parse(raw);
    }

    function checkStorageAccess() {
        const result = parseResult(
            callBridge("getStorageStatus")
        );

        if (!result.hasAccess) {
            throw new Error(
                "Akses penyimpanan belum tersedia. Jalankan askdir."
            );
        }

        return result;
    }

    function resolvePath(path) {
        const value = String(path || "").trim();

        if (!value) {
            throw new Error("Path file tidak boleh kosong.");
        }

        const segments = value.startsWith("/")
            ? []
            : currentDirectory.textContent
                .split("/")
                .filter(Boolean);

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
                        "Path tidak boleh keluar dari direktori utama TFM."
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

        return segments.join("/");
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

    function formatSize(bytes) {
        if (bytes < 1024) {
            return `${bytes} bytes`;
        }

        if (bytes < 1024 * 1024) {
            return `${(bytes / 1024).toFixed(1)} KB`;
        }

        return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
    }

    function updateDirtyState() {
        state.dirty =
            textarea.value !== state.originalContent;

        if (state.saving) {
            status.textContent = "SAVING";
            status.style.color = "var(--accent)";
        } else if (!state.editable) {
            status.textContent = "READ ONLY";
            status.style.color = "var(--muted)";
        } else if (state.dirty) {
            status.textContent = "UNSAVED";
            status.style.color = "var(--warning)";
        } else {
            status.textContent = "SAVED";
            status.style.color = "var(--accent)";
        }

        saveButton.disabled =
            state.saving ||
            !state.editable ||
            !state.dirty;
    }

    function openEditor(path) {
        try {
            checkStorageAccess();

            const resolvedPath = resolvePath(path);

            const result = parseResult(
                callBridge("openTextFile", resolvedPath)
            );

            if (!result.success) {
                throw new Error(
                    result.message || "Gagal membuka file."
                );
            }

            state.opened = true;
            state.path = resolvedPath;
            state.name = result.name || resolvedPath.split("/").pop();
            state.originalContent = result.content || "";
            state.dirty = false;
            state.saving = false;
            state.editable = result.editable === true;

            textarea.value = state.originalContent;
            textarea.readOnly = !state.editable;

            fileName.textContent = state.name;
            fileSize.textContent = formatSize(result.size || 0);

            panel.hidden = false;

            updateDirtyState();

            print(
                `Text editor opened: ${resolvedPath}`,
                "success"
            );

            if (!state.editable) {
                print(
                    "File hanya dapat dibaca. Izin tulis tidak tersedia.",
                    "warning"
                );
            }

            textarea.focus();

        } catch (error) {
            print(error.message, "error");
        }
    }

    function saveEditor() {
        if (
            !state.opened ||
            state.saving ||
            !state.editable
        ) {
            return;
        }

        if (textarea.value === state.originalContent) {
            updateDirtyState();
            return;
        }

        const content = textarea.value;
        const byteSize = new TextEncoder().encode(content).length;

        if (byteSize > MAX_FILE_SIZE) {
            print(
                "Isi file melebihi batas editor 1 MB.",
                "error"
            );
            return;
        }

        state.saving = true;
        updateDirtyState();

        try {
            checkStorageAccess();

            const result = parseResult(
                callBridge(
                    "saveTextFile",
                    state.path,
                    content
                )
            );

            if (!result.success) {
                throw new Error(
                    result.message || "Gagal menyimpan file."
                );
            }

            state.originalContent = content;
            state.dirty = false;

            fileSize.textContent = formatSize(
                result.size || byteSize
            );

            updateDirtyState();

            print(
                `File berhasil disimpan: ${state.path}`,
                "success"
            );

        } catch (error) {
            print(
                `Gagal menyimpan file: ${error.message}`,
                "error"
            );

        } finally {
            state.saving = false;
            updateDirtyState();
        }
    }

    function closeEditor(force = false) {
        if (!state.opened) {
            return;
        }

        if (
            !force &&
            state.dirty &&
            !window.confirm(
                "Ada perubahan yang belum disimpan. Tutup editor tanpa menyimpan?"
            )
        ) {
            return;
        }

        panel.hidden = true;

        textarea.value = "";
        textarea.readOnly = false;

        state.opened = false;
        state.path = "";
        state.name = "";
        state.originalContent = "";
        state.dirty = false;
        state.saving = false;
        state.editable = false;

        fileName.textContent = "No file selected";
        fileSize.textContent = "0 bytes";
        status.textContent = "READY";

        saveButton.disabled = true;

        commandInput.focus();

        print("Text editor closed.", "success");
    }

    function handleEditorCommand(raw) {
        const parts = parseCommand(raw);

        if (parts.length === 0) {
            return false;
        }

        const command = parts[0].toLowerCase();

        if (command !== "edit") {
            return false;
        }

        if (parts.length !== 2 || !parts[1].trim()) {
            print('Usage: edit "file-name.txt"', "warning");
            return true;
        }

        print(`TFM $ ${raw}`, "normal");
        openEditor(parts[1]);

        return true;
    }

    commandInput.addEventListener(
        "keydown",
        event => {
            if (event.key !== "Enter") {
                return;
            }

            if (panel.hidden) {
                const raw = commandInput.value.trim();

                if (!raw) {
                    return;
                }

                const parts = parseCommand(raw);

                if (
                    parts.length === 0 ||
                    parts[0].toLowerCase() !== "edit"
                ) {
                    return;
                }

                event.preventDefault();
                event.stopImmediatePropagation();

                commandInput.value = "";
                handleEditorCommand(raw);

                return;
            }

            if (
                state.opened &&
                state.dirty &&
                !window.confirm(
                    "Editor sedang terbuka. Tutup editor dan lanjutkan perintah?"
                )
            ) {
                event.preventDefault();
                event.stopImmediatePropagation();
                return;
            }

            if (state.opened) {
                closeEditor(true);
            }

        },
        true
    );

    textarea.addEventListener("input", () => {
        updateDirtyState();

        const byteSize = new TextEncoder().encode(
            textarea.value
        ).length;

        fileSize.textContent = formatSize(byteSize);
    });

    saveButton.addEventListener("click", saveEditor);

    closeButton.addEventListener("click", () => {
        closeEditor(false);
    });

    textarea.addEventListener("keydown", event => {
        if (
            (event.ctrlKey || event.metaKey) &&
            event.key.toLowerCase() === "s"
        ) {
            event.preventDefault();
            saveEditor();
        }
    });

    saveButton.disabled = true;

    console.log("TFM Text Editor module initialized.");
})();
