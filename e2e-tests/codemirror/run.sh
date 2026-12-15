#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

node - "$root" "$work" <<'NODE'
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const [root, work] = process.argv.slice(2);
const declarations = file => Object.fromEntries([...fs.readFileSync(path.join(root, file), "utf8")
    .matchAll(/@NpmPackage\(value = "([^"]+)", version = "([^"]+)"\)/g)]
    .map(match => [match[1], match[2]]));
const engine = declarations("engine/src/main/java/org/pacos/core/npmcomponents/NativeCodeMirror.java");
const api = declarations("modules/pacos-base/src/main/java/org/pacos/base/component/editor/NativeCodeMirror.java");
assert.deepEqual(engine, api);
assert.ok(Object.keys(engine).length > 0);
for (const version of Object.values(engine)) {
    assert.match(version, /^\d+\.\d+\.\d+$/);
}
fs.writeFileSync(path.join(work, "package.json"), JSON.stringify({
    private: true,
    dependencies: {...engine, lit: "3.3.3"},
    devDependencies: {esbuild: "0.28.2", playwright: "1.56.0"}
}, null, 2));
NODE

cp "$root/modules/pacos-common/src/main/resources/META-INF/frontend/js/codemirror/editor.js" "$work/editor.js"
cp "$root/modules/pacos-theme/src/main/resources/META-INF/resources/css/element/codemirror.css" "$work/codemirror.css"
cp "$root/e2e-tests/codemirror/probe.cjs" "$work/probe.cjs"

cd "$work"
npm install --ignore-scripts --no-audit --no-fund

node <<'NODE'
const assert = require("node:assert/strict");
const lock = require("./package-lock.json");
for (const name of ["@codemirror/state", "@codemirror/view"]) {
    const matches = Object.keys(lock.packages).filter(key => key.endsWith("/node_modules/" + name)
        || key === "node_modules/" + name);
    assert.deepEqual(matches, ["node_modules/" + name], "Duplicate CodeMirror package: " + name);
    console.log(name + "@" + lock.packages[matches[0]].version + " (one instance)");
}
NODE

npm ls @codemirror/state @codemirror/view --all
./node_modules/.bin/esbuild editor.js --bundle --format=iife --outfile=editor.bundle.js
node probe.cjs
