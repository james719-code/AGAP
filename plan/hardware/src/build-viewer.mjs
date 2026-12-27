// Bundle viewer.js and design-data.json into one HTML file that opens offline.
// Uses three and rolldown from frontend/node_modules (run `npm --prefix frontend ci` first).
import { readFileSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = (p) => fileURLToPath(new URL(p, import.meta.url));
const modules = here('../../../frontend/node_modules');
const require = createRequire(pathToFileURL(`${modules}/_.js`));
const { rolldown } = await import(pathToFileURL(require.resolve('rolldown')).href);
const bundle = await rolldown({ input: here('viewer.js'), resolve: { modules: [modules] } });
const { output } = await bundle.generate({ format: 'es', minify: true });
await bundle.close();
const code = output[0].code.replaceAll('</script', '<\\/script');
const drawing = readFileSync(here('../schematic/agap-bridge-rev-a.svg'), 'utf8').replace(/<title>.*?<\/title>/, '');
const html = readFileSync(here('viewer.html'), 'utf8').replace('<!--SCHEMATIC-->', () => drawing).replace('/*BUNDLE*/', () => code);
writeFileSync(here('../bridge-3d.html'), html);
console.log(`bridge-3d.html: ${Math.round(html.length / 1024)} KB`);
