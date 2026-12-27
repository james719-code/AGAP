import {Audio} from '@remotion/media';
import {type FC, type ReactNode, useEffect, useState} from 'react';
import {AbsoluteFill, Easing, Img, Sequence, interpolate, cancelRender, continueRender, delayRender, spring, staticFile, useCurrentFrame} from 'remotion';
import {AGAP_COLORS} from '../FastMotionKit';

const FONT = 'AGAP Marketing';
let fontReady: Promise<unknown> | undefined;
const loadFont = () => (fontReady ??= Promise.all(([['600', 'Semibold'], ['700', 'Bold']] as const).map(async ([weight, file]) => {
  const face = await new FontFace(FONT, `url(${staticFile(`fonts/marketing/AGAPDisplay-${file}.woff`)})`, {weight}).load();
  (document.fonts as unknown as Set<FontFace>).add(face);
})));

/** Holds rendering until the brand font is ready, so no frame falls back to Arial. */
const useBrandFont = () => {
  const [handle] = useState(() => delayRender('Loading brand font'));
  useEffect(() => { loadFont().then(() => continueRender(handle), cancelRender); }, [handle]);
};

/* Shared world for the vertical marketing videos: one ground line, flat shapes,
   one caption at a time. The lower 400px stays clear for social app controls. */
export const FPS = 30;
export const WIDTH = 1080;
export const HEIGHT = 1920;
export const GROUND = 1100;
export const C = {...AGAP_COLORS, idle: '#A9B8B3', faint: '#D3DCD8', night: '#0E1F1D', nightSoft: '#29443F'};

const CLAMP = {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'} as const;
const SMOOTH = {...CLAMP, easing: Easing.bezier(0.22, 1, 0.36, 1)} as const;

export const ease = (f: number, from: number, to: number) => interpolate(f, [from, to], [0, 1], SMOOTH);
export const ramp = (f: number, from: number, to: number) => interpolate(f, [from, to], [0, 1], CLAMP);
export const pop = (f: number, at: number) =>
  f < at ? 0 : spring({frame: f - at, fps: FPS, config: {mass: 0.7, damping: 14, stiffness: 190}});
export const mix = (a: number, b: number, t: number) => a + (b - a) * t;

/** Scales children in around a pivot, and out again. */
export const Pop: FC<{at: number; out?: number; x: number; y: number; children: ReactNode}> = ({at, out = Infinity, x, y, children}) => {
  const f = useCurrentFrame();
  const leaving = Number.isFinite(out) ? ease(f, out, out + 12) : 0;
  const s = pop(f, at) * (1 - leaving);
  if (s <= 0.001) return null;
  return <g transform={`translate(${x} ${y}) scale(${s}) translate(${-x} ${-y})`}>{children}</g>;
};

type CameraKey = [frame: number, x: number, zoom: number];

/** Pans and zooms along the ground line. `x` is the world position to centre on. */
export const Camera: FC<{keys: CameraKey[]; children: ReactNode}> = ({keys, children}) => {
  const f = useCurrentFrame();
  let [, x, zoom] = keys[0];
  for (let i = 1; i < keys.length; i++) {
    const t = interpolate(f, [keys[i][0], keys[i][0] + 36], [0, 1], {...CLAMP, easing: Easing.inOut(Easing.cubic)});
    x = mix(x, keys[i][1], t);
    zoom = mix(zoom, keys[i][2], t);
  }
  return <g transform={`translate(540 ${GROUND}) scale(${zoom}) translate(${-x} ${-GROUND})`}>{children}</g>;
};

export const Ground: FC<{color?: string}> = ({color = C.slate}) => (
  <rect x={-3000} y={GROUND} width={9000} height={9} fill={color}/>
);

/** Flat person standing on `y`, `h` pixels tall. */
export const Person: FC<{
  x: number; y?: number; h?: number; color?: string; head?: string; walk?: boolean; phone?: string; armsUp?: boolean; dashed?: boolean;
}> = ({x, y = GROUND, h = 170, color = C.idle, head, walk, phone, armsUp, dashed}) => {
  const f = useCurrentFrame();
  const swing = walk ? Math.sin(f / 3.2 + x) * 20 : 0;
  const body = 'M-20 -30V-55Q-20 -72 0 -72T20 -55V-30Z';
  if (dashed) {
    return <g transform={`translate(${x} ${y}) scale(${h / 100})`} fill="none" stroke={C.amber} strokeWidth={3} strokeDasharray="6 5" strokeDashoffset={-f / 3}>
      <circle cy={-86} r={12}/><path d="M-20 0V-55Q-20 -72 0 -72T20 -55V0Z"/>
    </g>;
  }
  return <g transform={`translate(${x} ${y}) scale(${h / 100})`} fill={color}>
    <rect x={-15} y={-34} width={12} height={34} rx={3} transform={`rotate(${swing} -9 -34)`}/>
    <rect x={3} y={-34} width={12} height={34} rx={3} transform={`rotate(${-swing} 9 -34)`}/>
    <path d={body}/>
    {armsUp && <path d="M-16 -62L-20 -104M16 -62L20 -104" stroke={color} strokeWidth={8} strokeLinecap="round"/>}
    <circle cy={-86} r={12} fill={head ?? color}/>
    {phone && <rect x={12} y={-62} width={13} height={22} rx={3} fill={phone} stroke={C.white} strokeWidth={2}/>}
  </g>;
};

export const House: FC<{x: number; y?: number; w?: number; wall?: string; roof?: string; window?: string; children?: ReactNode}> = ({
  x, y = GROUND, w = 260, wall = C.faint, roof = C.idle, window = C.white, children,
}) => <g transform={`translate(${x} ${y}) scale(${w / 260})`}>
  <rect x={-110} y={-190} width={220} height={190} fill={wall}/>
  <path d="M-140 -185L0 -300L140 -185Z" fill={roof}/>
  <rect x={-62} y={-150} width={124} height={92} rx={6} fill={window}/>
  <path d="M0 -150V-58M-62 -104H62" stroke={wall} strokeWidth={6}/>
  {children}
</g>;

/** Cell tower. `fall` tips it to the left, `live` shows the signal. */
export const Tower: FC<{x: number; h?: number; fall?: number; live?: number; color?: string}> = ({x, h = 460, fall = 0, live = 0, color = C.slate}) => {
  const f = useCurrentFrame();
  return <g transform={`translate(${x} ${GROUND}) scale(${h / 460}) rotate(${-fall * 90} -70 0)`} fill="none" stroke={color} strokeWidth={10} strokeLinecap="round" strokeLinejoin="round">
    <path d="M-70 0L-12 -400H12L70 0M-56 -96H56M-42 -196H42M-28 -292H28M-56 -96L42 -196M56 -96L-42 -196M-42 -196L28 -292M42 -196L-28 -292M0 -400V-440"/>
    <circle cy={-448} r={13} fill={live > 0 ? C.teal : color} stroke="none"/>
    {live > 0 && [0, 1, 2].map((i) => {
      const r = 45 + i * 36;
      const glow = live * (0.45 + 0.55 * Math.max(0, Math.sin(f / 6 - i)));
      return <path key={i} opacity={glow} stroke={C.teal} d={`M${-r * 0.7} ${-448 - r * 0.7}A${r} ${r} 0 0 0 ${-r * 0.7} ${-448 + r * 0.7}M${r * 0.7} ${-448 - r * 0.7}A${r} ${r} 0 0 1 ${r * 0.7} ${-448 + r * 0.7}`}/>;
    })}
  </g>;
};

export const SignalBars: FC<{x: number; y: number; size?: number; level: number; color?: string; off?: string}> = ({x, y, size = 1, level, color = C.teal, off = C.faint}) => (
  <g transform={`translate(${x} ${y}) scale(${size})`}>
    {[0, 1, 2, 3, 4].map((i) => {
      const h = 16 + i * 14;
      const fill = Math.max(0, Math.min(1, level - i));
      return <g key={i}>
        <rect x={i * 19} y={-h} width={13} height={h} rx={3} fill={off}/>
        <rect x={i * 19} y={-h * fill} width={13} height={h * fill} rx={3} fill={color}/>
      </g>;
    })}
  </g>
);

export const SosBadge: FC<{x: number; y: number; r?: number; color?: string; label?: string}> = ({x, y, r = 40, color = C.terracotta, label = 'SOS'}) => (
  <g transform={`translate(${x} ${y})`}>
    <circle r={r * 1.45} fill={color} opacity={0.18}/>
    <circle r={r} fill={color} stroke={C.white} strokeWidth={r * 0.1}/>
    {label === 'ok'
      ? <path d={`M${-r * 0.4} 0L${-r * 0.1} ${r * 0.32}L${r * 0.44} ${-r * 0.32}`} fill="none" stroke={C.white} strokeWidth={r * 0.17} strokeLinecap="round" strokeLinejoin="round"/>
      : <text textAnchor="middle" y={r * 0.24} fontSize={r * 0.68} fontWeight={700} fill={C.white}>{label}</text>}
  </g>
);

export type Pt = [number, number];
const HOP_LIFT = 130;

/** An SOS (or its reply) jumping between points, `per` frames per hop. */
export const Hops: FC<{points: Pt[]; start: number; per?: number; color?: string; label?: string; r?: number; keep?: boolean}> = ({
  points, start, per = 18, color = C.terracotta, label = 'SOS', r = 38, keep = true,
}) => {
  const f = useCurrentFrame();
  if (f < start) return null;
  const total = points.length - 1;
  const progress = Math.min(total, (f - start) / per);
  const leg = Math.min(total - 1, Math.floor(progress));
  const t = Easing.inOut(Easing.quad)(progress - leg);
  const [a, b] = [points[leg], points[leg + 1]];
  const arrived = progress >= total;
  return <g>
    {points.slice(0, -1).map((p, i) => {
      const q = points[i + 1];
      const done = Math.max(0, Math.min(1, i < leg ? 1 : i > leg ? 0 : t));
      return done > 0 && <path key={i} d={`M${p[0]} ${p[1]}Q${(p[0] + q[0]) / 2} ${Math.min(p[1], q[1]) - HOP_LIFT} ${q[0]} ${q[1]}`} pathLength={1} fill="none"
        stroke={color} strokeWidth={8} strokeLinecap="round" strokeDasharray={`${done} 1`} opacity={0.75}/>;
    })}
    {(keep || !arrived) && <SosBadge
      x={(1 - t) ** 2 * a[0] + 2 * t * (1 - t) * (a[0] + b[0]) / 2 + t * t * b[0]}
      y={(1 - t) ** 2 * a[1] + 2 * t * (1 - t) * (Math.min(a[1], b[1]) - HOP_LIFT) + t * t * b[1]}
      r={r} color={color} label={label}/>}
  </g>;
};

export const Rain: FC<{color?: string; opacity?: number}> = ({color = C.teal, opacity = 0.3}) => {
  const f = useCurrentFrame();
  return <g stroke={color} strokeWidth={3} strokeLinecap="round" opacity={opacity}>
    {Array.from({length: 60}, (_, i) => {
      const speed = 19 + (i % 5) * 4;
      const y = ((i * 211 + f * speed) % (GROUND + 80)) - 80;
      const x = (i * 337) % 1180 - 20 - y * 0.12;
      const len = Math.min(34 + (i % 4) * 10, GROUND - y);
      return len > 0 && <line key={i} x1={x} y1={y} x2={x - len * 0.12} y2={y + len}/>;
    })}
  </g>;
};

export type Beat = {at: number; lead?: string; punch: string; gap?: number};

const Captions: FC<{beats: Beat[]; end: number; dark: boolean}> = ({beats, end, dark}) => {
  const f = useCurrentFrame();
  let index = 0;
  beats.forEach((b, i) => { if (f >= b.at) index = i; });
  const beat = beats[index];
  const next = beats[index + 1]?.at ?? end;
  const out = 1 - ramp(f, next - 6, next);
  // The very first line is already on screen so the opening frame works as a thumbnail.
  const lead = beat.at === 0 ? 1 : ease(f, beat.at, beat.at + 9);
  const punchAt = beat.at + (beat.gap ?? (beat.lead ? 20 : 0));
  const punch = ease(f, punchAt, punchAt + 9);
  return <div style={{position: 'absolute', left: 70, right: 70, top: 1190, textAlign: 'center', opacity: out, textWrap: 'balance'}}>
    {beat.lead && <div style={{fontSize: 60, fontWeight: 600, lineHeight: 1.15, letterSpacing: '-.025em', color: dark ? '#B9CCC6' : C.muted, opacity: lead}}>{beat.lead}</div>}
    <div style={{fontSize: 94, fontWeight: 700, lineHeight: 1.04, letterSpacing: '-.045em', marginTop: 12, color: dark ? C.white : C.slate, opacity: punch, transform: `translateY(${(1 - punch) * 26}px)`}}>{beat.punch}</div>
  </div>;
};

export const END_FRAMES = 135;

const EndCard: FC<{line: string}> = ({line}) => {
  const f = useCurrentFrame();
  const words = ease(f, 14, 30), button = pop(f, 30);
  return <AbsoluteFill style={{background: C.paper, clipPath: `circle(${ease(f, 0, 22) * 1300}px at 540px ${GROUND - 200}px)`}}>
    <div style={{position: 'absolute', inset: '330px 80px auto', display: 'flex', flexDirection: 'column', alignItems: 'center', textAlign: 'center'}}>
      <Img src={staticFile('logos/agap-shield.png')} style={{width: 270, transform: `scale(${pop(f, 6)})`}}/>
      <Img src={staticFile('logos/agap-wordmark.png')} style={{width: 430, marginTop: 24, opacity: ease(f, 10, 22)}}/>
      <div style={{fontSize: 108, fontWeight: 700, lineHeight: 1, letterSpacing: '-.05em', color: C.slate, marginTop: 58, textWrap: 'balance', opacity: words, transform: `translateY(${(1 - words) * 36}px)`}}>{line}</div>
      <div style={{marginTop: 62, padding: '32px 62px', borderRadius: 99, background: C.terracotta, color: C.white, fontSize: 52, fontWeight: 700, letterSpacing: '-.025em', transform: `scale(${button})`}}>Get AGAP for Android</div>
      <div style={{marginTop: 28, fontSize: 34, fontWeight: 600, color: C.tealDark, opacity: button}}>github.com/james719-code/AGAP</div>
      <div style={{marginTop: 48, fontSize: 31, lineHeight: 1.35, fontWeight: 600, color: C.muted, opacity: ease(f, 36, 48)}}>Offline relay needs AGAP phones within range.<br/>AGAP does not replace 911.</div>
    </div>
  </AbsoluteFill>;
};

export type Sfx = [frame: number, name: 'pop' | 'hop' | 'fail' | 'thud' | 'chime'];

/** Frame, captions, end card and sound shared by every video. */
export const Film: FC<{
  beats: Beat[]; end: number; line: string; music: string; musicFrom?: number; sfx: Sfx[]; dark?: boolean; background?: string; children: ReactNode;
}> = ({beats, end, line, music, musicFrom = 0, sfx, dark = false, background, children}) => {
  useBrandFont();
  const total = end + END_FRAMES;
  return <AbsoluteFill style={{background: background ?? (dark ? C.night : C.paper), fontFamily: `'${FONT}', sans-serif`, overflow: 'hidden'}}>
    <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} style={{position: 'absolute', inset: 0}} fontFamily={`'${FONT}', sans-serif`}>{children}</svg>
    <Captions beats={beats} end={end} dark={dark}/>
    <Sequence from={end}><EndCard line={line}/></Sequence>
    <Audio src={staticFile(`audio/${music}.mp3`)} trimBefore={musicFrom}
      volume={(f) => 0.5 * interpolate(f, [0, 6, total - 36, total - 2], [0, 1, 1, 0], CLAMP)}/>
    {[...sfx, [end + 6, 'chime'] as Sfx].map(([at, name], i) => (
      <Sequence key={i} from={at} layout="none"><Audio src={staticFile(`audio/sfx/${name}.wav`)} volume={0.6}/></Sequence>
    ))}
  </AbsoluteFill>;
};
