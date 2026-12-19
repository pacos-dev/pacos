const assert = require("node:assert/strict");
const { chromium, firefox, webkit } = require("playwright");

async function run(name, engine) {
    const browser = await engine.launch({headless: true});
    try {
        const page = await browser.newPage();
        page.setDefaultTimeout(10000);
        const errors = [];
        page.on("pageerror", error => errors.push(error.message));
        await page.setContent(`
            <style>
                body { color-scheme: light; --pacos-background: white; --pacos-color-text: #202124;
                    --pacos-font-family-mono: monospace; }
                native-code-editor { display: block; width: 500px; height: 220px; }
            </style>
            <div id="first"></div><div id="second"></div><div id="shadow-host"></div><v-modal></v-modal>
        `);
        await page.addStyleTag({path: "./codemirror.css"});
        await page.evaluate(() => {
            document.querySelector("v-modal").initializeScope = () => {};
            globalThis.variableStorage = {
                getForScope: () => [{name: "pacosVariable", value: () => "value", description: "description"}]
            };
        });
        await page.addScriptTag({path: "./editor.bundle.js"});
        await page.evaluate(() => {
            const create = (parent, id) => {
                const editor = document.createElement("native-code-editor");
                editor.id = id;
                editor.lang = "SQL";
                editor.value = "SELECT 1";
                editor.scope = [{id: 1, name: "User"}];
                editor.completition = [{label: "customers", apply: "customers", type: "property", info: "table"}];
                parent.append(editor);
                return editor;
            };
            globalThis.a = create(document.querySelector("#first"), "a");
            globalThis.b = create(document.querySelector("#second"), "b");
            globalThis.shadow = document.querySelector("#shadow-host").attachShadow({mode: "open"});
            globalThis.c = create(globalThis.shadow, "c");
            globalThis.events = [];
            a.addEventListener("value-changed", event => events.push(event.detail.value));
        });
        await page.waitForFunction(() => globalThis.a?.editor && globalThis.b?.editor && globalThis.c?.editor);
        assert.equal(await page.evaluate(() => document.querySelectorAll(".cm-editor").length), 2);
        assert.equal(await page.evaluate(() => c.editor.root === shadow && a.editor.root === document
            && c.editor.dom.parentElement === c.querySelector("[data-pacos-editor-host]")), true);
        assert.equal(await page.evaluate(() => a.editor !== b.editor && a.getCodeFromClient() === "SELECT 1"), true);
        assert.equal(await page.evaluate(() => a.querySelector(".cm-line span")?.textContent), "SELECT");
        assert.equal(await page.evaluate(() => getComputedStyle(a.querySelector(".cm-line span")).color), "rgb(0, 51, 179)");

        await page.evaluate(() => { a.value = "cust"; });
        await page.waitForFunction(() => a.getCodeFromClient() === "cust");
        assert.equal(await page.evaluate(() => events.length), 0);
        await page.evaluate(() => { a.editor.dispatch({selection: {anchor: 4}}); a.editor.focus(); });
        await page.keyboard.press("Control+Space");
        await page.locator("#a .cm-tooltip-autocomplete").getByText("customers", {exact: true}).waitFor();
        // CodeMirror intentionally ignores acceptance keys immediately after opening the list.
        await page.waitForTimeout(180);
        await page.keyboard.press("Enter");
        await page.waitForFunction(() => a.getCodeFromClient() === "customers");
        assert.equal(await page.evaluate(() => events.at(-1)), "customers");

        await page.evaluate(() => {
            const container = document.querySelector("#first");
            container.style.cssText = "width:500px;overflow:hidden;transform:translateZ(0)";
            a.value = " ".repeat(48) + "cust";
        });
        await page.waitForFunction(() => a.getCodeFromClient().endsWith("cust"));
        await page.evaluate(() => {
            a.editor.dispatch({selection: {anchor: a.editor.state.doc.length}});
            a.editor.focus();
        });
        await page.keyboard.press("Control+Space");
        await page.locator("#a .cm-tooltip-autocomplete").getByText("customers", {exact: true}).waitFor();
        await page.waitForFunction(() => {
            const popup = a.querySelector(".cm-tooltip-autocomplete").getBoundingClientRect();
            const bounds = a.editor.dom.getBoundingClientRect();
            return popup.left >= bounds.left - 1 && popup.right <= bounds.right + 1;
        });
        await page.keyboard.press("Escape");
        await page.evaluate(() => document.querySelector("#first").removeAttribute("style"));

        await page.evaluate(() => { a.setLanguage("JSON"); a.value = "pacosV"; });
        await page.waitForFunction(() => a.getCodeFromClient() === "pacosV");
        await page.evaluate(() => { a.editor.dispatch({selection: {anchor: 6}}); a.editor.focus(); });
        await page.keyboard.press("Control+Space");
        await page.locator("#a .cm-tooltip-autocomplete").getByText("pacosVariable", {exact: true}).waitFor();
        await page.keyboard.press("Escape");

        await page.evaluate(() => {
            a.editor.dispatch({selection: {anchor: 1, head: 4}});
            globalThis.original = a.editor;
            shadow.append(a);
        });
        assert.equal(await page.evaluate(() => a.editor === original && a.editor.root === shadow), true);
        assert.deepEqual(await page.evaluate(() => a.getValueWithRangeSelection()), ["pacosV", 1, 4]);
        await page.evaluate(() => a.remove());
        await page.waitForFunction(() => !a.editor && original.destroyed);
        assert.deepEqual(await page.evaluate(() => a.getValueWithRangeSelection()), ["pacosV", 1, 4]);
        await page.evaluate(() => document.querySelector("#first").append(a));
        await page.waitForFunction(() => a.editor && a.editor !== original);
        assert.equal(await page.evaluate(() => a.editor.root === document), true);
        assert.deepEqual(await page.evaluate(() => a.getValueWithRangeSelection()), ["pacosV", 1, 4]);

        await page.evaluate(() => { a.setLanguage("SQL"); a.value = "SELECT 1"; });
        await page.waitForFunction(() => a.getCodeFromClient() === "SELECT 1");
        await page.evaluate(() => { a.editor.dispatch({selection: {anchor: 8}}); a.editor.focus(); });
        await page.keyboard.press("0");
        await page.waitForFunction(() => a.getCodeFromClient() === "SELECT 10");
        await page.evaluate(() => a.remove());
        await page.waitForFunction(() => !a.editor);
        await page.evaluate(() => document.querySelector("#first").append(a));
        await page.waitForFunction(() => a.editor);
        await page.evaluate(() => a.editor.focus());
        await page.keyboard.press(process.platform === "darwin" ? "Meta+z" : "Control+z");
        await page.waitForFunction(() => a.getCodeFromClient() === "SELECT 1");
        await page.evaluate(() => {
            document.querySelector("#first").style.cssText = "width:320px;overflow:hidden;transform:translateZ(0)";
            a.style.width = "100%";
            a.editor.requestMeasure();
            a.dynamicCompletion = true;
            globalThis.requests = [];
            a.$server = {requestCompletion: (...args) => requests.push(args)};
            a.value = "ord";
        });
        await page.waitForFunction(() => a.getCodeFromClient() === "ord" && a.editor.dom.getBoundingClientRect().width <= 321);
        await page.evaluate(() => { a.editor.dispatch({selection: {anchor: 3}}); a.editor.focus(); });
        await page.keyboard.press("Control+Space");
        await page.waitForFunction(() => requests.length === 1);
        assert.deepEqual(await page.evaluate(() => requests[0].slice(1)), ["ord", 3, true]);
        await page.evaluate(() => {
            a.receiveCompletion("obsolete", {from: 0, to: 3, items: [{label: "wrong"}]});
            a.receiveCompletion(a.pendingCompletion.id, {from: 0, to: 3, items: [{label: "orders", apply: "orders", info: "dbo.orders"}]});
        });
        await page.locator("#a .cm-tooltip-autocomplete").getByText("orders", {exact: true}).waitFor();
        await page.waitForFunction(() => {
            const list = a.querySelector(".cm-tooltip-autocomplete");
            const info = a.querySelector(".cm-completionInfo");
            if (!info) return false;
            const l = list.getBoundingClientRect(), r = info.getBoundingClientRect();
            return getComputedStyle(info).visibility === "hidden" ||
                r.right <= l.left + 1 || r.left >= l.right - 1 ||
                r.bottom <= l.top + 1 || r.top >= l.bottom - 1;
        });
        await page.waitForTimeout(180);
        await page.keyboard.press("Enter");
        await page.waitForFunction(() => a.getCodeFromClient() === "orders");
        await page.evaluate(() => { document.querySelector("#first").removeAttribute("style"); a.style.removeProperty("width"); });
        await page.evaluate(() => { a.value = "cust"; });
        await page.waitForFunction(() => a.getCodeFromClient() === "cust");
        await page.evaluate(() => { a.editor.dispatch({selection: {anchor: 4}}); a.editor.focus(); });
        await page.keyboard.press("Control+Space");
        await page.waitForFunction(() => requests.length >= 2);
        await page.evaluate(() => a.receiveCompletion(requests.at(-1)[0], null));
        await page.locator("#a .cm-tooltip-autocomplete").getByText("customers", {exact: true}).waitFor();
        await page.keyboard.press("Escape");
        await page.evaluate(() => {
            a.value = "ord";
        });
        await page.waitForFunction(() => a.getCodeFromClient() === "ord");
        const beforeLanguageChange = await page.evaluate(() => requests.length);
        await page.evaluate(() => {
            a.editor.dispatch({selection: {anchor: 3}});
            a.editor.focus();
        });
        await page.keyboard.press("Control+Space");
        await page.waitForFunction(count => requests.length > count, beforeLanguageChange);
        await page.evaluate(() => {
            const id = requests.at(-1)[0];
            a.setLanguage("JSON");
            a.receiveCompletion(id, {from: 0, to: 3, items: [{label: "obsoleteLanguage"}]});
        });
        assert.equal(await page.evaluate(() => a.pendingCompletion), undefined);
        assert.equal(await page.locator(".cm-tooltip-autocomplete").getByText("obsoleteLanguage").count(), 0);
        assert.equal(errors.length, 0, errors.join("\n"));
        console.log(name + ": PASS (mount, styling, static/variable completion, language switch, reparent, destroy/reattach, selection, undo, dynamic completion, stale response, fallback)");
    } finally {
        await browser.close();
    }
}

(async () => {
    const engines = {chromium, firefox, webkit};
    for (const name of (process.env.PACOS_CM_BROWSERS || "chromium,firefox").split(",")) {
        assert.ok(engines[name], "Unknown browser: " + name);
        await run(name, engines[name]);
    }
})().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
