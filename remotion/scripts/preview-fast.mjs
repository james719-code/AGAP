import fs from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {bundle} from '@remotion/bundler';
import {renderStill, selectComposition} from '@remotion/renderer';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const remotionRoot = path.resolve(__dirname, '..');
const entryPoint = path.resolve(remotionRoot, 'src/index.tsx');
const publicDir = path.resolve(remotionRoot, '../branding');
const outDir = path.resolve(remotionRoot, 'out/fast-promo-preview');

const PREVIEW_SHOTS = [
  {frame: 12, file: '000-cold-open-start.png'},
  {frame: 64, file: '001-cold-open-hero.png'},
  {frame: 100, file: '002-cut1-iris-expand.png'},
  {frame: 164, file: '003-brand-drop-hero.png'},
  {frame: 196, file: '004-cut2-whip-slide-left.png'},
  {frame: 288, file: '005-drag-sos-hero.png'},
  {frame: 316, file: '006-cut3-diagonal-shutter.png'},
  {frame: 408, file: '007-ble-mesh-hero.png'},
  {frame: 436, file: '008-cut4-zoom-through.png'},
  {frame: 524, file: '009-command-gis-hero.png'},
  {frame: 556, file: '010-cut5-whip-slide-up.png'},
  {frame: 644, file: '011-two-way-replies-hero.png'},
  {frame: 676, file: '012-cut6-split-curtain.png'},
  {frame: 744, file: '013-readiness-steps-hero.png'},
  {frame: 772, file: '014-cut7-shield-resolve.png'},
  {frame: 828, file: '015-cta-closer-hero.png'},
];

async function main() {
  fs.mkdirSync(outDir, {recursive: true});

  console.log('[preview:fast] Bundling Remotion project...');
  const serveUrl = await bundle({
    entryPoint,
    publicDir,
  });

  const composition = await selectComposition({
    serveUrl,
    id: 'FastPromo',
  });

  console.log(
    `[preview:fast] Rendering ${PREVIEW_SHOTS.length} stills for ${composition.id} (${composition.width}x${composition.height} @ ${composition.fps}fps, ${composition.durationInFrames}f)...`,
  );

  for (const shot of PREVIEW_SHOTS) {
    const output = path.join(outDir, shot.file);
    await renderStill({
      composition,
      serveUrl,
      output,
      frame: shot.frame,
      imageFormat: 'png',
    });
    console.log(`  rendered frame ${String(shot.frame).padStart(3, '0')} -> ${shot.file}`);
  }

  console.log(`[preview:fast] Done. Output directory: ${outDir}`);
}

main().catch((err) => {
  console.error('[preview:fast] Failed:', err);
  process.exit(1);
});
