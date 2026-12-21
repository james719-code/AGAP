import {Audio} from '@remotion/media';
import type React from 'react';
import {
  AbsoluteFill,
  Img,
  Sequence,
  interpolate,
  staticFile,
  useCurrentFrame,
} from 'remotion';
import {
  BrandDropScene,
  ColdOpenHookScene,
  CtaCloserScene,
  FeatureBleMeshScene,
  FeatureCommandGisScene,
  FeatureDragSOSScene,
  FeatureTwoWayRepliesScene,
  ReadinessStepsScene,
} from './FastFeatureScenes';
import {
  AGAP_COLORS,
  FAST_BPM,
  FAST_FPS,
  FAST_TOTAL_FRAMES,
  type FastTheme,
  HUD_Z_INDEX,
  SAFE_ZONE,
  type SceneTransitionVariant,
  TRANSITION_FRAMES,
  TransitionAccentOverlay,
  WIPE_Z_INDEX,
  beatIndex,
  beatPulse,
  getIncomingSceneStyle,
  getOutgoingSceneStyle,
} from './FastMotionKit';

export const fastFps = FAST_FPS;
export const fastFrames = FAST_TOTAL_FRAMES;

interface SceneSpec {
  id: string;
  label: string;
  tag: string;
  theme: FastTheme;
  from: number;
  durationInFrames: number;
  Component: React.FC;
}

interface CutSpec {
  cutFrame: number;
  variant: SceneTransitionVariant;
  primaryColor: string;
  secondaryColor: string;
}

const SCENES: readonly SceneSpec[] = [
  {
    id: 'cold-open',
    label: '01 · BLACKOUT HOOK',
    tag: 'STORM FAILSAFE',
    theme: 'dark',
    from: 0,
    durationInFrames: 96,
    Component: ColdOpenHookScene,
  },
  {
    id: 'brand-drop',
    label: '02 · AGAP IDENTITY',
    tag: 'DUAL-CHANNEL SOS',
    theme: 'light',
    from: 96,
    durationInFrames: 96,
    Component: BrandDropScene,
  },
  {
    id: 'drag-sos',
    label: '03 · DRAG TO SOS',
    tag: 'ONE-GESTURE ALERT',
    theme: 'dark',
    from: 192,
    durationInFrames: 120,
    Component: FeatureDragSOSScene,
  },
  {
    id: 'ble-mesh',
    label: '04 · 21B BLE MESH',
    tag: '15 HOPS · ₱0 LOAD',
    theme: 'light',
    from: 312,
    durationInFrames: 120,
    Component: FeatureBleMeshScene,
  },
  {
    id: 'command-gis',
    label: '05 · GIS DISPATCH',
    tag: 'COMMAND CENTER',
    theme: 'dark',
    from: 432,
    durationInFrames: 120,
    Component: FeatureCommandGisScene,
  },
  {
    id: 'two-way-replies',
    label: '06 · 13B REPLIES',
    tag: 'OFFLINE CATALOG',
    theme: 'light',
    from: 552,
    durationInFrames: 120,
    Component: FeatureTwoWayRepliesScene,
  },
  {
    id: 'readiness',
    label: '07 · 3-STEP SETUP',
    tag: 'BEFORE THE STORM',
    theme: 'dark',
    from: 672,
    durationInFrames: 96,
    Component: ReadinessStepsScene,
  },
  {
    id: 'cta-closer',
    label: '08 · GET AGAP',
    tag: 'ANDROID 9.0+ APK',
    theme: 'light',
    from: 768,
    durationInFrames: 96,
    Component: CtaCloserScene,
  },
];

const CUT_TRANSITIONS: readonly CutSpec[] = [
  {
    cutFrame: 96,
    variant: 'iris-expand',
    primaryColor: AGAP_COLORS.terracotta,
    secondaryColor: AGAP_COLORS.amber,
  },
  {
    cutFrame: 192,
    variant: 'whip-slide-left',
    primaryColor: AGAP_COLORS.terracotta,
    secondaryColor: AGAP_COLORS.amber,
  },
  {
    cutFrame: 312,
    variant: 'diagonal-shutter',
    primaryColor: AGAP_COLORS.teal,
    secondaryColor: AGAP_COLORS.amber,
  },
  {
    cutFrame: 432,
    variant: 'zoom-through',
    primaryColor: AGAP_COLORS.teal,
    secondaryColor: AGAP_COLORS.white,
  },
  {
    cutFrame: 552,
    variant: 'whip-slide-up',
    primaryColor: AGAP_COLORS.teal,
    secondaryColor: AGAP_COLORS.amber,
  },
  {
    cutFrame: 672,
    variant: 'split-curtain',
    primaryColor: AGAP_COLORS.terracotta,
    secondaryColor: AGAP_COLORS.amber,
  },
  {
    cutFrame: 768,
    variant: 'shield-resolve',
    primaryColor: AGAP_COLORS.amber,
    secondaryColor: AGAP_COLORS.teal,
  },
];

const FONT_STACK = 'LT, Arial, sans-serif';
const MONO_STACK = 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace';
const HUD_BLEND_FRAMES = 8;
const CLAMP = {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'} as const;

function parseHexRgb(hex: string): [number, number, number] {
  const clean = hex.replace('#', '');
  const num = Number.parseInt(clean, 16);
  return [(num >> 16) & 255, (num >> 8) & 255, num & 255];
}

function mixHex(hexA: string, hexB: string, t: number): string {
  const clamped = Math.max(0, Math.min(1, t));
  const [r1, g1, b1] = parseHexRgb(hexA);
  const [r2, g2, b2] = parseHexRgb(hexB);
  const r = Math.round(r1 + (r2 - r1) * clamped);
  const g = Math.round(g1 + (g2 - g1) * clamped);
  const b = Math.round(b1 + (b2 - b1) * clamped);
  return `rgb(${r}, ${g}, ${b})`;
}

function mixRgba(
  rgbaA: readonly [number, number, number, number],
  rgbaB: readonly [number, number, number, number],
  t: number,
): string {
  const clamped = Math.max(0, Math.min(1, t));
  const r = Math.round(rgbaA[0] + (rgbaB[0] - rgbaA[0]) * clamped);
  const g = Math.round(rgbaA[1] + (rgbaB[1] - rgbaA[1]) * clamped);
  const b = Math.round(rgbaA[2] + (rgbaB[2] - rgbaA[2]) * clamped);
  const a = (rgbaA[3] + (rgbaB[3] - rgbaA[3]) * clamped).toFixed(3);
  return `rgba(${r}, ${g}, ${b}, ${a})`;
}

interface SceneTransitionContainerProps {
  sceneDuration: number;
  inVariant?: SceneTransitionVariant;
  outVariant?: SceneTransitionVariant;
  children: React.ReactNode;
}

const SceneTransitionContainer: React.FC<SceneTransitionContainerProps> = ({
  sceneDuration,
  inVariant,
  outVariant,
  children,
}) => {
  const frame = useCurrentFrame();
  const denom = Math.max(1, TRANSITION_FRAMES - 1);

  let transitionStyle: React.CSSProperties = {};
  if (outVariant && frame >= sceneDuration) {
    const localT = Math.min(1, (frame - sceneDuration) / denom);
    transitionStyle = getOutgoingSceneStyle(outVariant, localT);
  } else if (inVariant && frame < TRANSITION_FRAMES) {
    const localT = Math.max(0, frame / denom);
    transitionStyle = getIncomingSceneStyle(inVariant, localT);
  }

  return <AbsoluteFill style={transitionStyle}>{children}</AbsoluteFill>;
};

const PersistentHud: React.FC = () => {
  const frame = useCurrentFrame();
  const pulse = beatPulse(frame, FAST_BPM, FAST_FPS);
  const beat = beatIndex(frame, FAST_BPM, FAST_FPS) + 1;

  let activeIdx = 0;
  for (let i = 0; i < SCENES.length; i++) {
    if (frame >= SCENES[i].from) {
      activeIdx = i;
    }
  }
  const activeScene = SCENES[activeIdx];
  const isDark = activeScene.theme === 'dark';
  const currDark = isDark ? 1 : 0;
  const prevDark = activeIdx > 0 && SCENES[activeIdx - 1].theme === 'dark' ? 1 : currDark;
  const blendT =
    activeIdx > 0
      ? interpolate(
          frame,
          [activeScene.from, activeScene.from + HUD_BLEND_FRAMES],
          [0, 1],
          CLAMP,
        )
      : 1;
  const darkness = prevDark + (currDark - prevDark) * blendT;

  const inkColor = mixHex(AGAP_COLORS.slate, AGAP_COLORS.white, darkness);
  const mutedColor = mixHex(AGAP_COLORS.muted, '#A5BCB5', darkness);
  const pillBg = mixRgba([23, 44, 41, 0.06], [255, 255, 255, 0.08], darkness);
  const pillBorder = mixRgba([221, 227, 223, 1], [255, 255, 255, 0.16], darkness);
  const railTrackBg = mixRgba([23, 44, 41, 0.14], [255, 255, 255, 0.18], darkness);
  const logoPillBg = mixRgba([255, 255, 255, 0.88], [255, 255, 255, 1], darkness);
  const logoPillBorder = mixHex(AGAP_COLORS.rule, '#E5ECE9', darkness);
  const tagBg = mixRgba([240, 249, 251, 1], [242, 165, 64, 0.16], darkness);
  const tagBorder = mixRgba([191, 224, 230, 1], [242, 165, 64, 0.45], darkness);
  const tagInk = mixHex(AGAP_COLORS.tealDark, AGAP_COLORS.amber, darkness);
  const bpmInk = mixHex(AGAP_COLORS.terracotta, AGAP_COLORS.amber, darkness);

  const seconds = (frame / FAST_FPS).toFixed(1).padStart(4, '0');
  const totalSeconds = (FAST_TOTAL_FRAMES / FAST_FPS).toFixed(1);

  return (
    <AbsoluteFill
      style={{
        zIndex: HUD_Z_INDEX,
        pointerEvents: 'none',
        fontFamily: FONT_STACK,
      }}
    >
      {/* Top Safe Zone HUD: y = 0..104px */}
      <div
        style={{
          position: 'absolute',
          top: 0,
          left: 0,
          right: 0,
          height: 104,
          paddingLeft: SAFE_ZONE.left,
          paddingRight: 1920 - SAFE_ZONE.right,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
        }}
      >
        {/* Left: AGAP multicolor wordmark (clean white pill on dark backgrounds) */}
        <div
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 14,
            padding: `${(6 + darkness * 2).toFixed(1)}px ${(12 + darkness * 4).toFixed(1)}px`,
            borderRadius: 14,
            backgroundColor: logoPillBg,
            border: `1.5px solid ${logoPillBorder}`,
            boxShadow:
              darkness > 0.5
                ? '0 8px 24px rgba(0, 0, 0, 0.28)'
                : '0 4px 14px rgba(23, 44, 41, 0.06)',
          }}
        >
          <Img
            src={staticFile('logos/agap-wordmark.png')}
            style={{
              height: 36,
              width: 'auto',
              display: 'block',
              objectFit: 'contain',
            }}
          />
          <span
            style={{
              width: 1.5,
              height: 22,
              backgroundColor: AGAP_COLORS.rule,
            }}
          />
          <span
            style={{
              fontFamily: MONO_STACK,
              fontSize: 13,
              fontWeight: 700,
              letterSpacing: '0.09em',
              color: AGAP_COLORS.tealDark,
              textTransform: 'uppercase',
            }}
          >
            PH EMERGENCY MESH
          </span>
        </div>

        {/* Right: Active scene chip & beat pulse dot */}
        <div
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 14,
          }}
        >
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 10,
              padding: '9px 16px',
              borderRadius: 999,
              backgroundColor: pillBg,
              border: `1.5px solid ${pillBorder}`,
            }}
          >
            <span
              style={{
                width: 10,
                height: 10,
                borderRadius: '50%',
                backgroundColor:
                  activeIdx === 0 || activeIdx === 2
                    ? AGAP_COLORS.terracotta
                    : AGAP_COLORS.teal,
                transform: `scale(${1 + pulse * 0.45})`,
                boxShadow: `0 0 ${Math.round(8 + pulse * 12)}px ${
                  activeIdx === 0 || activeIdx === 2
                    ? AGAP_COLORS.terracotta
                    : AGAP_COLORS.amber
                }`,
              }}
            />
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 14,
                fontWeight: 700,
                letterSpacing: '0.08em',
                color: inkColor,
              }}
            >
              {activeScene.label}
            </span>
          </div>

          <div
            style={{
              padding: '9px 14px',
              borderRadius: 999,
              backgroundColor: tagBg,
              border: `1.5px solid ${tagBorder}`,
              fontFamily: MONO_STACK,
              fontSize: 13,
              fontWeight: 700,
              letterSpacing: '0.08em',
              color: tagInk,
            }}
          >
            {activeScene.tag}
          </div>
        </div>
      </div>

      {/* Bottom Safe Zone HUD: y = 1004..1080px */}
      <div
        style={{
          position: 'absolute',
          bottom: 0,
          left: 0,
          right: 0,
          height: 76,
          paddingLeft: SAFE_ZONE.left,
          paddingRight: 1920 - SAFE_ZONE.right,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 32,
        }}
      >
        {/* 8-segment beat-locked progress rail */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 8,
            flex: 1,
          }}
        >
          {SCENES.map((scene, idx) => {
            const sceneProgress = Math.max(
              0,
              Math.min(1, (frame - scene.from + 1) / scene.durationInFrames),
            );
            const isPast = idx < activeIdx;
            const isActive = idx === activeIdx;
            const fillRatio = isPast ? 1 : isActive ? sceneProgress : 0;
            const fillColor = isPast
              ? AGAP_COLORS.teal
              : isActive
                ? AGAP_COLORS.amber
                : 'transparent';

            return (
              <div
                key={scene.id}
                style={{
                  position: 'relative',
                  flex: scene.durationInFrames,
                  height: 7,
                  borderRadius: 999,
                  backgroundColor: railTrackBg,
                  overflow: 'hidden',
                }}
              >
                <div
                  style={{
                    position: 'absolute',
                    left: 0,
                    top: 0,
                    bottom: 0,
                    width: `${fillRatio * 100}%`,
                    backgroundColor: fillColor,
                    borderRadius: 999,
                  }}
                />
              </div>
            );
          })}
        </div>

        {/* Right telemetry micro-readout */}
        <div
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 16,
            fontFamily: MONO_STACK,
            fontSize: 13,
            fontWeight: 700,
            letterSpacing: '0.08em',
            color: mutedColor,
            flexShrink: 0,
          }}
        >
          <span>4G/5G + OFFLINE BLE</span>
          <span style={{opacity: 0.45}}>|</span>
          <span style={{color: inkColor}}>
            {seconds}s / {totalSeconds}s
          </span>
          <span style={{opacity: 0.45}}>|</span>
          <span
            style={{
              color: bpmInk,
            }}
          >
            B{String(beat).padStart(2, '0')} · {FAST_BPM} BPM
          </span>
        </div>
      </div>
    </AbsoluteFill>
  );
};

export const FastPromo: React.FC = () => {
  return (
    <AbsoluteFill
      style={{
        backgroundColor: AGAP_COLORS.slate,
        fontFamily: FONT_STACK,
        overflow: 'hidden',
      }}
    >
      {/* Synchronized 150 BPM OST & SFX track (resolved via publicDir: ../branding) */}
      <Audio
        name="AGAP Fast Promo OST · 150 BPM"
        src={staticFile('audio/soundtrack-fast.wav')}
        volume={0.96}
      />

      {/* 8 Alternating High-Contrast Scenes with 10-frame coupled cut transitions */}
      {SCENES.map((scene, idx) => {
        const SceneComponent = scene.Component;
        const inVariant = idx > 0 ? CUT_TRANSITIONS[idx - 1].variant : undefined;
        const outVariant =
          idx < SCENES.length - 1 ? CUT_TRANSITIONS[idx].variant : undefined;
        const seqDuration =
          scene.durationInFrames + (outVariant ? TRANSITION_FRAMES : 0);

        return (
          <Sequence
            key={scene.id}
            name={scene.label}
            from={scene.from}
            durationInFrames={seqDuration}
          >
            <SceneTransitionContainer
              sceneDuration={scene.durationInFrames}
              inVariant={inVariant}
              outVariant={outVariant}
            >
              <SceneComponent />
            </SceneTransitionContainer>
          </Sequence>
        );
      })}

      {/* Persistent Safe-Zone HUD (zIndex: 40) */}
      <PersistentHud />

      {/* Crisp Leading-Edge Transition Accents strictly ABOVE Persistent HUD (zIndex: 80) */}
      {CUT_TRANSITIONS.map((cut) => (
        <Sequence
          key={`cut-accent-${cut.cutFrame}`}
          name={`Transition ${cut.variant} @ ${cut.cutFrame}`}
          from={cut.cutFrame}
          durationInFrames={TRANSITION_FRAMES}
        >
          <TransitionAccentOverlay
            variant={cut.variant}
            durationInFrames={TRANSITION_FRAMES}
            primaryColor={cut.primaryColor}
            secondaryColor={cut.secondaryColor}
            zIndex={WIPE_Z_INDEX}
          />
        </Sequence>
      ))}
    </AbsoluteFill>
  );
};
