import {Compartment, EditorState} from "@codemirror/state";
import {HighlightStyle, syntaxHighlighting} from "@codemirror/language";
import {xmlLanguage} from "@codemirror/lang-xml";
import {jsonLanguage} from "@codemirror/lang-json";
import {htmlLanguage} from "@codemirror/lang-html";
import {javascriptLanguage} from "@codemirror/lang-javascript";
import {javaLanguage} from "@codemirror/lang-java";
import {StandardSQL} from "@codemirror/lang-sql";
import {tags} from "@lezer/highlight";
import {html, LitElement} from "lit";
import {EditorView, tooltips} from "@codemirror/view";
import {basicSetup} from "codemirror";
import {autocompletion} from "@codemirror/autocomplete";

const pacosHighlightStyle = HighlightStyle.define([
    {tag: tags.meta, color: "var(--pacos-editor-comment, light-dark(#808080, #7a8b78))"},
    {tag: tags.link, textDecoration: "underline"},
    {tag: tags.heading, textDecoration: "underline", fontWeight: "bold"},
    {tag: tags.emphasis, fontStyle: "italic"},
    {tag: tags.strong, fontWeight: "bold"},
    {tag: tags.strikethrough, textDecoration: "line-through"},
    {tag: tags.keyword, color: "var(--pacos-editor-keyword, light-dark(#0033b3, #cf8e6d))"},
    {tag: [tags.atom, tags.bool, tags.number, tags.literal],
        color: "var(--pacos-editor-number, light-dark(#1750eb, #2aacb8))"},
    {tag: [tags.string, tags.regexp, tags.escape, tags.special(tags.string)],
        color: "var(--pacos-editor-string, light-dark(#067d17, #6aab73))"},
    {tag: [tags.variableName, tags.definition(tags.variableName), tags.local(tags.variableName)],
        color: "var(--pacos-editor-variable, currentColor)"},
    {tag: [tags.function(tags.variableName), tags.function(tags.propertyName)],
        color: "var(--pacos-editor-function, light-dark(#00627a, #56a8f5))"},
    {tag: [tags.propertyName, tags.attributeName, tags.typeName, tags.className, tags.namespace, tags.tagName],
        color: "var(--pacos-editor-property, light-dark(#871094, #c77dbb))"},
    {tag: tags.comment, color: "var(--pacos-editor-comment, light-dark(#808080, #7a8b78))"},
    {tag: tags.invalid, color: "var(--pacos-color-error, #e53935)"}
]);

const COMPLETION_DEBOUNCE_MS = 200;
const COMPLETION_TIMEOUT_MS = 2500;

const editorSizing = EditorView.theme({"&": {height: "100%"}});

// Keep popups inside the visible editor rather than the clipping desktop window.
const editorTooltips = tooltips({
    tooltipSpace: view => {
        const bounds = view.dom.getBoundingClientRect();
        const viewport = view.dom.ownerDocument.documentElement;
        return {
            left: Math.max(0, bounds.left),
            right: Math.min(viewport.clientWidth, bounds.right),
            top: Math.max(0, bounds.top),
            bottom: Math.min(viewport.clientHeight, bounds.bottom)
        };
    }
});

// Keep completion documentation separate from the selectable rows.
function positionCompletionInfo(view, list, option, info, space) {
    const gap = 4;
    const right = space.right - list.right - gap;
    const left = list.left - space.left - gap;
    const below = space.bottom - list.bottom - gap;
    const above = list.top - space.top - gap;
    const width = Math.min(info.right - info.left, space.right - space.left);
    const height = info.bottom - info.top;
    const top = Math.max(space.top, Math.min(option.top, space.bottom - height)) - list.top;
    if (right >= width || left >= width) {
        return {style: `left:${right >= width ? list.right - list.left + gap : -width - gap}px;right:auto;top:${top}px;bottom:auto;max-width:${width}px`};
    }
    if (below >= height || above >= height) {
        const x = Math.max(space.left, Math.min(list.left, space.right - width)) - list.left;
        const y = below >= height ? list.bottom - list.top + gap : -height - gap;
        return {style: `left:${x}px;right:auto;top:${y}px;bottom:auto;max-width:${width}px`};
    }
    return {style: "visibility:hidden"};
}

/**
 * Shared PacOS editor. Retains the light-DOM host for existing theme integration;
 * the CodeMirror view is mounted in its actual document or enclosing shadow root.
 */
export class MyNativeCodeEditor extends LitElement {

    static get properties() {
        return {
            value: String,
            lang: String,
            completition: {type: Array},
            scope: {type: Array},
            dynamicCompletion: Boolean
        };
    }

    constructor() {
        super();
        this.value = "";
        this.language = new Compartment();
        this.editor = undefined;
        this.detachedState = undefined;
        this.completionSequence = 0;
        this.pendingCompletion = undefined;
    }

    createRenderRoot() {
        return this;
    }

    render() {
        return html`<div data-pacos-editor-host style="width:100%;height:100%"></div>`;
    }

    connectedCallback() {
        super.connectedCallback();
        if (this.hasUpdated) {
            this.mountEditor();
        }
    }

    disconnectedCallback() {
        super.disconnectedCallback();
        // Synchronous DOM moves must not destroy the live editor or its undo history.
        queueMicrotask(() => {
            if (!this.isConnected && this.editor) {
                this.cancelCompletion();
                this.detachedState = this.editor.state;
                this.editor.destroy();
                this.editor = undefined;
            }
        });
    }

    firstUpdated() {
        const vModal = document.querySelector("v-modal");
        if (vModal) {
            vModal.initializeScope(this.scope);
        }
        this.mountEditor();
    }

    mountEditor() {
        const host = this.querySelector("[data-pacos-editor-host]");
        if (!this.isConnected || !host) {
            return;
        }
        const root = host.getRootNode();
        if (this.editor) {
            this.editor.setRoot(root);
            this.editor.requestMeasure();
            return;
        }

        // Preserve the document, selection and undo history if Vaadin reattaches this instance.
        const state = this.detachedState
            ? this.restoreState()
            : EditorState.create({
                doc: this.value || "",
                extensions: [
                    basicSetup,
                    this.language.of(this.languageExtensions()),
                    autocompletion({positionInfo: positionCompletionInfo}),
                    syntaxHighlighting(pacosHighlightStyle),
                    editorSizing,
                    editorTooltips,
                    EditorView.updateListener.of(update => this.publishValue(update))
                ]
            });
        this.editor = new EditorView({state, parent: host, root});
        this.detachedState = undefined;
    }

    restoreState() {
        const state = this.detachedState;
        const value = this.value || "";
        const changes = state.doc.toString() === value
            ? undefined
            : {from: 0, to: state.doc.length, insert: value};
        return state.update({
            changes,
            effects: this.language.reconfigure(this.languageExtensions())
        }).state;
    }

    languageExtensions() {
        const language = this.getLang();
        return [
            language,
            language.data.of({
                autocomplete: context => this.dynamicCompletion
                    ? this.requestDynamicCompletion(context)
                    : this.myCompletions(context, this.scope, this.completition)
            })
        ];
    }

    publishValue(update) {
        if (!update.docChanged) {
            return;
        }
        const value = update.state.doc.toString();
        if (value !== this.value) {
            this.value = value;
            this.dispatchEvent(new CustomEvent("value-changed", {
                detail: {value},
                bubbles: true,
                composed: true
            }));
        }
    }

    /** Combines existing static suggestions with the current PacOS variable scope. */
    myCompletions(context, scopes, completions) {
        const word = context.matchBefore(/\w*/);
        if (!word || (word.from === word.to && !context.explicit)) {
            return null;
        }
        const options = [];
        if (scopes && globalThis.variableStorage) {
            for (const scope of scopes) {
                const variables = globalThis.variableStorage.getForScope(scope.id + "#" + scope.name);
                for (const variable of variables) {
                    options.push({
                        label: variable.name,
                        apply: "{{" + variable.name + "}}",
                        type: "variable",
                        info: "Current value: " + variable.value() + " -- " + variable.description
                    });
                }
            }
        }
        if (completions) {
            options.push(...completions);
        }
        return {from: word.from, options};
    }

    requestDynamicCompletion(context) {
        this.cancelCompletion();
        const fallback = this.myCompletions(context, this.scope, this.completition);
        if (!this.$server || context.aborted) {
            return fallback;
        }
        const id = String(++this.completionSequence);
        return new Promise(resolve => {
            const finish = result => {
                if (this.pendingCompletion?.id !== id) {
                    return;
                }
                clearTimeout(this.pendingCompletion.timer);
                clearTimeout(this.pendingCompletion.debounce);
                this.pendingCompletion = undefined;
                resolve(result);
            };
            const timer = setTimeout(() => finish(fallback), COMPLETION_TIMEOUT_MS);
            this.pendingCompletion = {id, finish, fallback, context, timer};
            context.addEventListener("abort", () => finish(null), {onDocChange: true});
            const send = () => Promise.resolve().then(() => {
                if (this.pendingCompletion?.id === id && !context.aborted) {
                    return this.$server.requestCompletion(id, context.state.doc.toString(), context.pos, context.explicit);
                }
            }).catch(() => finish(fallback));
            if (context.explicit) {
                send();
            } else {
                this.pendingCompletion.debounce = setTimeout(send, COMPLETION_DEBOUNCE_MS);
            }
        });
    }

    receiveCompletion(id, result) {
        const pending = this.pendingCompletion;
        if (!pending || pending.id !== id) {
            return;
        }
        if (pending.context.aborted) {
            pending.finish(null);
            return;
        }
        pending.finish(result ? {
            from: result.from,
            to: result.to,
            options: [...result.items, ...(pending.fallback?.from === result.from
                && (pending.fallback.to ?? pending.context.pos) === result.to
                ? pending.fallback.options : [])]
        } : pending.fallback);
    }

    cancelCompletion() {
        this.pendingCompletion?.finish(null);
    }

    setEditorValue(text = "") {
        if (!this.editor) {
            this.value = text;
            return;
        }
        if (this.editor.state.doc.toString() !== text) {
            this.editor.dispatch({changes: {from: 0, to: this.editor.state.doc.length, insert: text}});
        }
    }

    getLang() {
        switch (this.lang) {
            case "XML": return xmlLanguage;
            case "HTML": return htmlLanguage;
            case "JAVASCRIPT": return javascriptLanguage;
            case "JAVA": return javaLanguage;
            case "SQL": return StandardSQL.language;
            default: return jsonLanguage;
        }
    }

    updated(changedProperties) {
        super.updated(changedProperties);
        if (changedProperties.has("value") && this.editor) {
            this.setEditorValue(this.value);
        }
    }

    setLanguage(value) {
        this.cancelCompletion();
        this.lang = value;
        if (this.editor) {
            this.editor.dispatch({effects: this.language.reconfigure(this.languageExtensions())});
        }
    }

    setValueFromServer(value) {
        this.setEditorValue(value);
    }

    getCodeFromClient() {
        return this.editor?.state.doc.toString() ?? this.value ?? "";
    }

    getValueWithRangeSelection() {
        const value = this.getCodeFromClient();
        const range = (this.editor?.state ?? this.detachedState)?.selection.main;
        return [value, Math.min(range?.from ?? 0, value.length), Math.min(range?.to ?? 0, value.length)];
    }
}

customElements.define("native-code-editor", MyNativeCodeEditor);
