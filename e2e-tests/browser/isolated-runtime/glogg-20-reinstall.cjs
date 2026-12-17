const {chromium} = require('playwright');
const fs = require('fs');
const {execFileSync} = require('child_process');
const path = require('path');
const env = process.env;
if (env.PACOS_E2E_DISPOSABLE !== 'true') throw Error('Disposable environment confirmation required');
for (const k of ['PACOS_E2E_URL', 'PACOS_E2E_CONTAINER', 'PACOS_E2E_PID', 'PACOS_E2E_HOST_PID', 'PACOS_E2E_GLOGG_JAR']) if (!env[k]) throw Error('Missing ' + k);
const d = path.resolve(env.PACOS_E2E_EVIDENCE || 'target/glogg-20-reinstall-' + Date.now());
fs.mkdirSync(d, {recursive: true});
const j = (...a) => execFileSync('docker', ['exec', env.PACOS_E2E_CONTAINER, 'jcmd', env.PACOS_E2E_PID, ...a], {encoding: 'utf8', timeout: 45000, maxBuffer: 64 * 1024 * 1024});

function snap(n) {
    j('GC.run');
    for (const [k, a] of Object.entries({
        heap: ['GC.heap_info'],
        classes: ['VM.classloader_stats'],
        hist: ['GC.class_histogram'],
        threads: ['Thread.print']
    })) fs.writeFileSync(`${d}/${n}-${k}.txt`, j(...a));
    const fd = execFileSync('docker', ['exec', env.PACOS_E2E_CONTAINER, 'ls', '-l', '/proc/' + env.PACOS_E2E_PID + '/fd'], {encoding: 'utf8'});
    fs.writeFileSync(`${d}/${n}-fd.txt`, fd);
    if (fd.split('\n').some(x => x.includes('pacos-plugin-libs-') && x.includes('(deleted)'))) throw Error('Leaked private archive');
    console.log(n, 'privateFD', fd.split('\n').filter(x => x.includes('pacos-plugin-libs-')).length, 'deletedPrivateFD', fd.split('\n').filter(x => x.includes('pacos-plugin-libs-') && x.includes('(deleted)')).length);
    console.log(n, 'RSS', execFileSync('ps', ['-p', env.PACOS_E2E_HOST_PID, '-o', 'rss='], {encoding: 'utf8'}).trim(), 'loaders', j('VM.classloader_stats').split('\n').filter(x => x.includes('PluginClassLoader')).length);
    console.log(n, j('GC.heap_info').split('\n').slice(1, 5).join(' '));
}

(async () => {
    const b = await chromium.launch();
    try {
        let p = await b.newPage({viewport: {width: 1600, height: 1000}});
        await p.goto(env.PACOS_E2E_URL.replace(/\/$/, '') + '/desktop');
        const app = async n => {
            await p.getByRole('button', {name: 'Applications', exact: true}).click();
            await p.locator('.applications-modal span.title').filter({hasText: new RegExp('^' + n + '$')}).click();
        };
        const close = async () => {
            const c = p.getByRole('button', {name: 'Close window', exact: true});
            await c.click();
            await c.waitFor({state: 'hidden'});
        };
        await app('Settings');
        await p.getByText('Plugin management', {exact: true}).click();
        await p.waitForTimeout(1500);
        console.log(await p.locator('body').innerText());
        console.log(await p.locator('vaadin-grid-cell-content:visible').allTextContents());
        snap('reinstall-functional-start');
        let cells = p.locator('vaadin-grid-cell-content:visible');
        const action = async () => {
            let index = 0, found = false;
            for (const c of await cells.allTextContents()) {
                if (c.trim().startsWith('Glogg')) found = true;
                if (c.trim().startsWith('Actions') && c.includes('···')) {
                    if (found) break;
                    index++;
                }
            }
            if (!found) throw Error('missing Glogg');
            await p.locator('vaadin-menu-bar-item:visible').filter({hasText: 'Actions'}).nth(index).click();
        };
        const status = async expected => {
            for (let k = 0; k < 100; k++) {
                const a = await cells.allTextContents();
                const i = a.findIndex(x => x.trim().startsWith('Glogg'));
                if (i >= 0 && a.slice(i + 1, i + 4).some(x => x.trim() === expected)) return;
                await p.waitForTimeout(300);
            }
            throw Error('Status not reached: ' + expected);
        };
        const present = async () => (await cells.allTextContents()).some(x => x.trim().startsWith('Glogg'));
        const waitState = async expected => {
            for (let k = 0; k < 200; k++) {
                if (await present() === expected) return;
                await p.waitForTimeout(300);
            }
            throw Error('Glogg presence not reached: ' + expected);
        };
        const install = async () => {
            await p.getByText('Upload plugin', {exact: true}).click();
            await p.locator('vaadin-upload input[type=file]').setInputFiles(env.PACOS_E2E_GLOGG_JAR);
            await p.getByRole('button', {name: 'Install plugin', exact: true}).click({timeout: 60000});
            await p.waitForTimeout(3000);
            if (await p.getByRole('button', {name: 'Ok', exact: true}).isVisible()) await p.getByRole('button', {name: 'Ok', exact: true}).click();
            await p.close();
            p = await b.newPage({viewport: {width: 1600, height: 1000}});
            await p.goto(env.PACOS_E2E_URL.replace(/\/$/, '') + '/desktop');
            await app('Settings');
            await p.getByText('Plugin management', {exact: true}).click();
            cells = p.locator('vaadin-grid-cell-content:visible');
            await p.waitForTimeout(1500);
            await waitState(true);
            await status('Plugin is running');
        };
        if (!await present()) await install();
        snap('baseline-installed');
        for (let i = 1; i <= 20; i++) {
            await action();
            await p.getByText('Uninstall plugin', {exact: true}).click();
            await p.getByText('The plugin will be disabled and removed (only the library)', {exact: false}).waitFor();
            await p.getByRole('button', {name: 'Ok', exact: true}).click();
            await waitState(false);
            snap('uninstall-' + i);
            await install();
            snap('install-' + i);
        }
        snap('reinstall-final');
    } finally {
        await b.close()
    }
})().catch(e => {
    console.error(e.message);
    process.exitCode = 1
})
