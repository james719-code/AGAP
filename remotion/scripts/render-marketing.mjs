// Renders the marketing videos into /marketing.
//   node scripts/render-marketing.mjs [id ...]              full videos
//   node scripts/render-marketing.mjs --stills <dir> [id]   one frame every half second, for review
import {mkdirSync} from 'node:fs';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {bundle} from '@remotion/bundler';
import {getCompositions, renderFrames, renderMedia} from '@remotion/renderer';

const path = (relative) => fileURLToPath(new URL(relative, import.meta.url));
const args = process.argv.slice(2);
const stillsDir = args[0] === '--stills' ? args.splice(0, 2)[1] : null;
const outDir = path('../../marketing');
mkdirSync(outDir, {recursive: true});

const serveUrl = await bundle({entryPoint: path('../src/index.tsx'), publicDir: path('../../branding')});
const films = (await getCompositions(serveUrl)).filter(({id}) => /^0\d-/.test(id) && (!args.length || args.includes(id)));
if (!films.length) throw new Error(`No marketing video matches: ${args.join(', ')}`);

// One bundle, two videos at a time: separate processes would fight over the bundler cache.
const queue = [...films];
const renderNext = async () => {
  const composition = queue.shift();
  if (!composition) return;
  if (stillsDir) {
    const outputDir = join(stillsDir, composition.id);
    mkdirSync(outputDir, {recursive: true});
    await renderFrames({composition, serveUrl, outputDir, inputProps: {}, muted: true, concurrency: 3, imageFormat: 'jpeg', everyNthFrame: 15, scale: 0.35, onStart: () => {}, onFrameUpdate: () => {}});
  } else {
    await renderMedia({composition, serveUrl, codec: 'h264', crf: 18, concurrency: 4, outputLocation: join(outDir, `${composition.id}.mp4`)});
  }
  console.log(`done ${composition.id} (${(composition.durationInFrames / composition.fps).toFixed(1)}s)`);
  await renderNext();
};
await Promise.all([renderNext(), renderNext()]);
