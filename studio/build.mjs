import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import { fileURLToPath } from 'node:url';
const read = name => readFileSync(new URL(name, import.meta.url), 'utf8');
const sdk = stripTypeScriptTypes(read('../sdk/index.ts')).replace(/^export function /gm, 'function ');
const version = JSON.parse(read('../sdk/package.json')).version;
const html = read('shell.html')
    .replaceAll('Mobs Studio', 'Mobs Studio ' + version)
    .replace('/*STYLES*/', () => read('editor.css') + '\n' + read('replay.css') + '\n' + read('tuning.css'))
    .replace('/*COMPONENTS*/', () => [
        '(() => {', sdk, 'Object.assign(window, {defineMobs, mobsYaml});})();',
        'window.demoReplay=' + JSON.stringify(JSON.parse(read('sample.json'))) + ';',
        read('editor.js'), read('replay.js'), read('tuning.js')
    ].join('\n').replace(/<\/script/gi, '<\\/script'));
mkdirSync(new URL('../target/', import.meta.url), {recursive: true});
const dest = new URL('../target/Mobs-Studio.html', import.meta.url);
writeFileSync(dest, html);
console.log(fileURLToPath(dest));
