import type {CSSProperties, ReactNode} from 'react';
import {
  AbsoluteFill,
  Easing,
  interpolate,
  spring,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';

export const FAST_FPS = 30;
export const FAST_BPM = 150;
export const FRAMES_PER_BEAT = 12;
export const FRAMES_PER_BAR = 48;
export const FAST_TOTAL_FRAMES = 864;
export const HUD_Z_INDEX = 40;
export const WIPE_Z_INDEX = 80;

export const SAFE_ZONE = {
  left: 96,
  right: 1824,
  top: 112,
  bottom: 976,
  width: 1728,
  height: 864,
} as const;

/** Crisp 0–12 frame spring for UI entrances and typography. */
export const SNAPPY_SPRING = {
  mass: 0.55,
  damping: 14,
  stiffness: 320,
  overshootClamping: false,
} as const;

/** High-energy impact spring with slight overshoot for slams and badges. */
export const PUNCH_SPRING = {
  mass: 0.45,
  damping: 10,
  stiffness: 380,
  overshootClamping: false,
} as const;

/** Brand palette tokens synced with branding/palette.css. */
export const AGAP_COLORS = {
  terracotta: '#B93323',
  terracottaDark: '#98291D',
  terracottaTint: '#FDF4F2',
  teal: '#176E7E',
  tealDark: '#125764',
  tealTint: '#F0F9FB',
  amber: '#F2A540',
  slate: '#172C29',
  paper: '#F5F6F3',
  white: '#FFFFFF',
  muted: '#546760',
  rule: '#DDE3DF',
} as const;

export type FastTheme = 'dark' | 'light';
export type WipeVariant = 'whip-left' | 'whip-right' | 'diagonal-slash' | 'zoom-flash';

const CLAMP = {
  extrapolateLeft: 'clamp',
  extrapolateRight: 'clamp',
} as const;

const FONT_STACK = 'LT, Arial, sans-serif';

/** Zero-indexed beat counter for a given frame at the specified BPM and FPS. */
export const beatIndex = (
  frame: number,
  bpm: number = FAST_BPM,
  fps: number = FAST_FPS,
): number => {
  const framesPerBeat = (fps * 60) / bpm;
  if (framesPerBeat <= 0) {
    return 0;
  }
  return Math.floor(Math.max(0, frame) / framesPerBeat);
};

/** Sharp 0..1 percussive decay peaking at 1.0 on each beat boundary. */
export const beatPulse = (
  frame: number,
  bpm: number = FAST_BPM,
  fps: number = FAST_FPS,
): number => {
  const framesPerBeat = (fps * 60) / bpm;
  if (framesPerBeat <= 0 || frame < 0) {
    return 0;
  }
  const phase = (frame % framesPerBeat) / framesPerBeat;
  const decay = Math.exp(-5.5 * phase);
  const floor = Math.exp(-5.5);
  return Math.max(0, Math.min(1, (decay - floor) / (1 - floor)));
};

export interface KineticWordSlamProps {
  text: string;
  delay?: number;
  color?: string;
  fontSize?: number;
  align?: 'left' | 'center' | 'right';
  letterSpacing?: string;
  lineHeight?: number;
  style?: CSSProperties;
}

/** High-velocity per-word typography slam settling within 0–12 frames. */
export const KineticWordSlam: React.FC<KineticWordSlamProps> = ({
  text,
  delay = 0,
  color = AGAP_COLORS.white,
  fontSize = 96,
  align = 'left',
  letterSpacing = '-0.045em',
  lineHeight = 0.96,
  style,
}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const words = text.split(' ').filter((w) => w.length > 0);
  const stagger = words.length > 3 ? 1.5 : 2;

  return (
    <div
      style={{
        fontFamily: FONT_STACK,
        fontWeight: 700,
        fontSize,
        color,
        textAlign: align,
        letterSpacing,
        lineHeight,
        ...style,
      }}
    >
      {words.map((word, index) => {
        const wordDelay = delay + index * stagger;
        const local = frame - wordDelay;
        if (local < 0) {
          return (
            <span
              key={`${word}-${index}`}
              style={{
                display: 'inline-block',
                opacity: 0,
                marginRight: index < words.length - 1 ? '0.24em' : 0,
              }}
            >
              {word}
            </span>
          );
        }

        const pop = spring({
          frame: local,
          fps,
          config: PUNCH_SPRING,
        });
        const opacity = interpolate(local, [0, 3], [0, 1], CLAMP);
        const scale = interpolate(pop, [0, 1], [1.28, 1]);
        const translateY = interpolate(pop, [0, 1], [24, 0]);
        const skewY = interpolate(pop, [0, 1], [4, 0]);

        return (
          <span
            key={`${word}-${index}`}
            style={{
              display: 'inline-block',
              opacity,
              transform: `translate3d(0, ${translateY}px, 0) scale(${scale}) skewY(${skewY}deg)`,
              transformOrigin:
                align === 'right'
                  ? 'right bottom'
                  : align === 'center'
                    ? 'center bottom'
                    : 'left bottom',
              marginRight: index < words.length - 1 ? '0.24em' : 0,
            }}
          >
            {word}
          </span>
        );
      })}
    </div>
  );
};

export interface SplitMaskRevealProps {
  children: ReactNode;
  delay?: number;
  direction?: 'up' | 'down' | 'left' | 'right';
  duration?: number;
  style?: CSSProperties;
}

/** Directional overflow-masked reveal with snappy exponential deceleration. */
export const SplitMaskReveal: React.FC<SplitMaskRevealProps> = ({
  children,
  delay = 0,
  direction = 'up',
  duration = 10,
  style,
}) => {
  const frame = useCurrentFrame();
  const safeDuration = Math.max(1, duration);
  const progress = interpolate(frame, [delay, delay + safeDuration], [0, 1], {
    ...CLAMP,
    easing: Easing.bezier(0.16, 1, 0.3, 1),
  });
  const opacity = interpolate(
    frame,
    [delay, delay + Math.min(3, safeDuration)],
    [0, 1],
    CLAMP,
  );

  const offset = (1 - progress) * 105;
  const transform =
    direction === 'up'
      ? `translate3d(0, ${offset}%, 0)`
      : direction === 'down'
        ? `translate3d(0, ${-offset}%, 0)`
        : direction === 'left'
          ? `translate3d(${offset}%, 0, 0)`
          : `translate3d(${-offset}%, 0, 0)`;

  return (
    <div
      style={{
        overflow: 'hidden',
        ...style,
      }}
    >
      <div
        style={{
          opacity,
          transform,
          willChange: 'transform, opacity',
        }}
      >
        {children}
      </div>
    </div>
  );
};

export interface HighlightSweepProps {
  text: string;
  delay?: number;
  duration?: number;
  highlightColor?: string;
  textColor?: string;
  fontSize?: number;
  fontWeight?: number;
  padding?: string;
  style?: CSSProperties;
}

/** Kinetic highlighter bar sweep with crisp leading edge and tight attack. */
export const HighlightSweep: React.FC<HighlightSweepProps> = ({
  text,
  delay = 0,
  duration = 10,
  highlightColor = AGAP_COLORS.amber,
  textColor = AGAP_COLORS.slate,
  fontSize = 42,
  fontWeight = 700,
  padding = '8px 20px',
  style,
}) => {
  const frame = useCurrentFrame();
  const safeDuration = Math.max(1, duration);
  const sweep = interpolate(frame, [delay, delay + safeDuration], [0, 1], {
    ...CLAMP,
    easing: Easing.bezier(0.16, 1, 0.3, 1),
  });
  const textOpacity = interpolate(
    frame,
    [delay + 1, delay + Math.min(5, safeDuration)],
    [0, 1],
    CLAMP,
  );
  const edgeOpacity =
    sweep > 0.02 && sweep < 0.98 ? Math.sin(sweep * Math.PI) * 0.85 : 0;

  return (
    <div
      style={{
        position: 'relative',
        display: 'inline-block',
        overflow: 'hidden',
        borderRadius: 10,
        padding,
        fontFamily: FONT_STACK,
        fontSize,
        fontWeight,
        lineHeight: 1.08,
        letterSpacing: '-0.025em',
        color: textColor,
        opacity: frame < delay ? 0 : 1,
        ...style,
      }}
    >
      <div
        style={{
          position: 'absolute',
          inset: 0,
          backgroundColor: highlightColor,
          transform: `scaleX(${sweep})`,
          transformOrigin: 'left center',
        }}
      />
      {edgeOpacity > 0 && (
        <div
          style={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            left: `${sweep * 100}%`,
            width: 6,
            transform: 'translateX(-100%)',
            backgroundColor: AGAP_COLORS.white,
            opacity: edgeOpacity,
          }}
        />
      )}
      <span
        style={{
          position: 'relative',
          zIndex: 1,
          opacity: textOpacity,
          display: 'inline-block',
        }}
      >
        {text}
      </span>
    </div>
  );
};

export interface RhythmicCounterProps {
  from?: number;
  to: number;
  delay?: number;
  duration?: number;
  prefix?: string;
  suffix?: string;
  decimals?: number;
  color?: string;
  fontSize?: number;
  label?: string;
  labelColor?: string;
  style?: CSSProperties;
}

/** Snappy tabular-numeral counter with spring entrance and finish pop. */
export const RhythmicCounter: React.FC<RhythmicCounterProps> = ({
  from = 0,
  to,
  delay = 0,
  duration = 12,
  prefix = '',
  suffix = '',
  decimals = 0,
  color = AGAP_COLORS.slate,
  fontSize = 84,
  label,
  labelColor = AGAP_COLORS.muted,
  style,
}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const local = frame - delay;
  const safeDuration = Math.max(1, duration);

  const progress = interpolate(local, [0, safeDuration], [0, 1], {
    ...CLAMP,
    easing: Easing.bezier(0.12, 1, 0.25, 1),
  });
  const enter = spring({
    frame: Math.max(0, local),
    fps,
    config: SNAPPY_SPRING,
  });
  const lockPop =
    local >= safeDuration
      ? interpolate(local - safeDuration, [0, 3, 8], [0, 0.05, 0], CLAMP)
      : 0;

  const value = from + (to - from) * progress;
  const formatted =
    decimals > 0 ? value.toFixed(decimals) : Math.round(value).toString();
  const opacity = interpolate(local, [0, 3], [0, 1], CLAMP);
  const scale = interpolate(enter, [0, 1], [0.84, 1]) + lockPop;

  return (
    <div
      style={{
        display: 'inline-flex',
        flexDirection: 'column',
        fontFamily: FONT_STACK,
        opacity: local < 0 ? 0 : opacity,
        transform: `scale(${scale})`,
        transformOrigin: 'left center',
        ...style,
      }}
    >
      <div
        style={{
          fontSize,
          fontWeight: 700,
          lineHeight: 0.95,
          letterSpacing: '-0.04em',
          fontVariantNumeric: 'tabular-nums',
          color,
        }}
      >
        {prefix}
        {formatted}
        {suffix}
      </div>
      {label ? (
        <div
          style={{
            marginTop: 8,
            fontSize: Math.max(16, Math.round(fontSize * 0.24)),
            fontWeight: 700,
            letterSpacing: '0.09em',
            textTransform: 'uppercase',
            color: labelColor,
          }}
        >
          {label}
        </div>
      ) : null}
    </div>
  );
};

export interface EnergyBadgeProps {
  label: string;
  delay?: number;
  accentColor?: string;
  backgroundColor?: string;
  textColor?: string;
  borderColor?: string;
  icon?: ReactNode;
  pulse?: boolean;
  style?: CSSProperties;
}

/** Tactile status pill with punch spring attack and optional beat-locked pulse. */
export const EnergyBadge: React.FC<EnergyBadgeProps> = ({
  label,
  delay = 0,
  accentColor = AGAP_COLORS.teal,
  backgroundColor = AGAP_COLORS.white,
  textColor = AGAP_COLORS.slate,
  borderColor,
  icon,
  pulse = false,
  style,
}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const local = frame - delay;

  const pop = spring({
    frame: Math.max(0, local),
    fps,
    config: PUNCH_SPRING,
  });
  const opacity = interpolate(local, [0, 3], [0, 1], CLAMP);
  const beatBoost = pulse && local >= 6 ? beatPulse(frame, FAST_BPM, fps) : 0;
  const scale = interpolate(pop, [0, 1], [0.72, 1]) + beatBoost * 0.035;
  const translateY = interpolate(pop, [0, 1], [14, 0]);
  const resolvedBorder = borderColor ?? accentColor;

  return (
    <div
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: 10,
        padding: '10px 20px',
        borderRadius: 999,
        backgroundColor,
        color: textColor,
        border: `2px solid ${resolvedBorder}`,
        fontFamily: FONT_STACK,
        fontSize: 22,
        fontWeight: 700,
        letterSpacing: '0.05em',
        lineHeight: 1.1,
        whiteSpace: 'nowrap',
        boxShadow:
          beatBoost > 0.05
            ? `0 0 0 ${Math.round(beatBoost * 7)}px ${accentColor}33`
            : '0 8px 20px rgba(23, 44, 41, 0.14)',
        opacity: local < 0 ? 0 : opacity,
        transform: `translate3d(0, ${translateY}px, 0) scale(${scale})`,
        ...style,
      }}
    >
      {icon ? (
        <span
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: accentColor,
          }}
        >
          {icon}
        </span>
      ) : (
        <span
          style={{
            width: 10,
            height: 10,
            borderRadius: '50%',
            backgroundColor: accentColor,
            flexShrink: 0,
          }}
        />
      )}
      <span>{label}</span>
    </div>
  );
};

export interface ShockwaveRingProps {
  x: number;
  y: number;
  delay?: number;
  duration?: number;
  size?: number;
  color?: string;
  strokeWidth?: number;
}

/** Dual concentric impact shockwave centered at (x, y). */
export const ShockwaveRing: React.FC<ShockwaveRingProps> = ({
  x,
  y,
  delay = 0,
  duration = 16,
  size = 240,
  color = AGAP_COLORS.amber,
  strokeWidth = 4,
}) => {
  const frame = useCurrentFrame();
  const local = frame - delay;
  const safeDuration = Math.max(2, duration);

  if (local < 0 || local > safeDuration) {
    return null;
  }

  const progress = interpolate(local, [0, safeDuration], [0, 1], {
    ...CLAMP,
    easing: Easing.out(Easing.cubic),
  });
  const secondaryProgress = interpolate(
    local - 2,
    [0, Math.max(1, safeDuration - 2)],
    [0, 1],
    {
      ...CLAMP,
      easing: Easing.out(Easing.cubic),
    },
  );

  const primaryScale = interpolate(progress, [0, 1], [0.16, 1]);
  const primaryOpacity = interpolate(progress, [0, 0.2, 1], [0.95, 0.85, 0], CLAMP);
  const currentStroke = Math.max(1, strokeWidth * (1 - progress * 0.55));

  const secondaryScale = interpolate(secondaryProgress, [0, 1], [0.12, 0.84]);
  const secondaryOpacity =
    local >= 2
      ? interpolate(secondaryProgress, [0, 0.25, 1], [0.7, 0.55, 0], CLAMP)
      : 0;

  return (
    <div
      style={{
        position: 'absolute',
        left: x,
        top: y,
        width: size,
        height: size,
        transform: 'translate(-50%, -50%)',
        pointerEvents: 'none',
      }}
    >
      <div
        style={{
          position: 'absolute',
          inset: 0,
          borderRadius: '50%',
          border: `${currentStroke}px solid ${color}`,
          transform: `scale(${primaryScale})`,
          opacity: primaryOpacity,
        }}
      />
      {secondaryOpacity > 0 && (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            borderRadius: '50%',
            border: `${Math.max(1, strokeWidth * 0.6)}px solid ${color}`,
            transform: `scale(${secondaryScale})`,
            opacity: secondaryOpacity,
          }}
        />
      )}
    </div>
  );
};

export interface DynamicGridBackgroundProps {
  theme: FastTheme;
  accentColor?: string;
  bpm?: number;
  fps?: number;
}

/** Beat-reactive architectural grid backdrop supporting dark and light AGAP themes. */
export const DynamicGridBackground: React.FC<DynamicGridBackgroundProps> = ({
  theme,
  accentColor = AGAP_COLORS.teal,
  bpm = FAST_BPM,
  fps = FAST_FPS,
}) => {
  const frame = useCurrentFrame();
  const pulse = beatPulse(frame, bpm, fps);
  const isDark = theme === 'dark';

  const baseBg = isDark ? AGAP_COLORS.slate : AGAP_COLORS.paper;
  const gridLineColor = isDark
    ? `rgba(245, 246, 243, ${(0.065 + pulse * 0.045).toFixed(3)})`
    : `rgba(23, 44, 41, ${(0.055 + pulse * 0.035).toFixed(3)})`;
  const subGridColor = isDark
    ? 'rgba(245, 246, 243, 0.025)'
    : 'rgba(23, 44, 41, 0.022)';

  const driftX = -((frame * 1.4) % 96);
  const driftY = -((frame * 0.9) % 96);
  const glowOpacity = (isDark ? 0.24 : 0.13) + pulse * (isDark ? 0.12 : 0.07);

  return (
    <AbsoluteFill
      style={{
        backgroundColor: baseBg,
        overflow: 'hidden',
      }}
    >
      {/* Ambient radial accent glow */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background: `radial-gradient(circle at 74% 34%, ${accentColor} 0%, transparent 58%)`,
          opacity: glowOpacity,
          transform: `scale(${1 + pulse * 0.03})`,
        }}
      />

      {/* Secondary warm corner counterweight */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background: isDark
            ? `radial-gradient(circle at 18% 82%, ${AGAP_COLORS.terracotta} 0%, transparent 48%)`
            : `radial-gradient(circle at 16% 84%, ${AGAP_COLORS.amber} 0%, transparent 45%)`,
          opacity: isDark ? 0.14 + pulse * 0.05 : 0.08 + pulse * 0.04,
        }}
      />

      {/* Fine 48px tactical subgrid */}
      <div
        style={{
          position: 'absolute',
          inset: -96,
          backgroundImage: `linear-gradient(to right, ${subGridColor} 1px, transparent 1px), linear-gradient(to bottom, ${subGridColor} 1px, transparent 1px)`,
          backgroundSize: '48px 48px',
          transform: `translate3d(${driftX}px, ${driftY}px, 0)`,
        }}
      />

      {/* Primary 96px architectural module grid aligned to safe zone */}
      <div
        style={{
          position: 'absolute',
          inset: -96,
          backgroundImage: `linear-gradient(to right, ${gridLineColor} 1px, transparent 1px), linear-gradient(to bottom, ${gridLineColor} 1px, transparent 1px)`,
          backgroundSize: '96px 96px',
          transform: `translate3d(${driftX}px, ${driftY}px, 0)`,
        }}
      />

      {/* Subtle safe-zone framing ticks */}
      <div
        style={{
          position: 'absolute',
          left: SAFE_ZONE.left,
          top: SAFE_ZONE.top,
          right: 1920 - SAFE_ZONE.right,
          bottom: 1080 - SAFE_ZONE.bottom,
          border: `1px solid ${
            isDark ? 'rgba(221, 227, 223, 0.08)' : 'rgba(23, 44, 41, 0.06)'
          }`,
          pointerEvents: 'none',
        }}
      />
    </AbsoluteFill>
  );
};

export interface TransitionWipeProps {
  variant: WipeVariant;
  durationInFrames?: number;
  primaryColor?: string;
  secondaryColor?: string;
  tertiaryColor?: string;
  zIndex?: number;
}

/**
 * Centered high-speed ribbon wipe designed for 16-frame sequences (0..15)
 * with continuous in-out cubic motion so velocity peaks at the cut instead of stalling.
 */
export const TransitionWipe: React.FC<TransitionWipeProps> = ({
  variant,
  durationInFrames = 16,
  primaryColor = AGAP_COLORS.slate,
  secondaryColor = AGAP_COLORS.teal,
  tertiaryColor = AGAP_COLORS.amber,
  zIndex = WIPE_Z_INDEX,
}) => {
  const frame = useCurrentFrame();
  const lastFrame = Math.max(2, durationInFrames - 1);

  if (frame < 0 || frame > lastFrame) {
    return null;
  }

  const phase = interpolate(frame, [0, lastFrame], [0, 1], {
    ...CLAMP,
    easing: Easing.inOut(Easing.cubic),
  });

  if (variant === 'whip-left' || variant === 'whip-right') {
    const dir = variant === 'whip-left' ? 1 : -1;
    const x = interpolate(phase, [0, 1], [dir * 2240, -dir * 2240]);
    const ribbonW = 420;

    return (
      <AbsoluteFill
        style={{
          zIndex,
          pointerEvents: 'none',
          overflow: 'hidden',
        }}
      >
        <div
          style={{
            position: 'absolute',
            top: -120,
            bottom: -120,
            left: 960 - ribbonW * 0.5,
            width: ribbonW,
            backgroundColor: tertiaryColor,
            transform: `translate3d(${x - dir * 130}px, 0, 0) skewX(-12deg)`,
            opacity: 0.9,
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: -120,
            bottom: -120,
            left: 960 - ribbonW * 0.65,
            width: ribbonW * 1.3,
            backgroundColor: secondaryColor,
            transform: `translate3d(${x - dir * 55}px, 0, 0) skewX(-12deg)`,
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: -120,
            bottom: -120,
            left: 960 - ribbonW * 0.45,
            width: ribbonW * 0.9,
            backgroundColor: primaryColor,
            transform: `translate3d(${x + dir * 20}px, 0, 0) skewX(-12deg)`,
          }}
        />
      </AbsoluteFill>
    );
  }

  if (variant === 'diagonal-slash') {
    const tx = interpolate(phase, [0, 1], [2350, -2350]);
    const ribbonW = 460;

    return (
      <AbsoluteFill
        style={{
          zIndex,
          pointerEvents: 'none',
          overflow: 'hidden',
        }}
      >
        <div
          style={{
            position: 'absolute',
            left: '50%',
            top: '50%',
            width: 2700,
            height: 2100,
            transform: 'translate(-50%, -50%) rotate(-24deg)',
          }}
        >
          <div
            style={{
              position: 'absolute',
              top: 0,
              bottom: 0,
              left: 1350 - ribbonW * 0.5,
              width: ribbonW,
              backgroundColor: tertiaryColor,
              transform: `translate3d(${tx - 110}px, 0, 0)`,
            }}
          />
          <div
            style={{
              position: 'absolute',
              top: 0,
              bottom: 0,
              left: 1350 - ribbonW * 0.65,
              width: ribbonW * 1.3,
              backgroundColor: secondaryColor,
              transform: `translate3d(${tx - 35}px, 0, 0)`,
            }}
          />
          <div
            style={{
              position: 'absolute',
              top: 0,
              bottom: 0,
              left: 1350 - ribbonW * 0.4,
              width: ribbonW * 0.8,
              backgroundColor: primaryColor,
              transform: `translate3d(${tx + 40}px, 0, 0)`,
            }}
          />
        </div>
      </AbsoluteFill>
    );
  }

  // variant === 'zoom-flash': crisp short translucent exposure flash + thin ring
  const flashOpacity = interpolate(phase, [0, 0.25, 0.5, 0.8, 1], [0, 0.42, 0.55, 0.14, 0], CLAMP);
  const ringScale = interpolate(phase, [0, 1], [0.25, 1.85], CLAMP);
  const ringOpacity = interpolate(phase, [0, 0.2, 0.75, 1], [0, 0.9, 0.35, 0], CLAMP);

  return (
    <AbsoluteFill
      style={{
        zIndex,
        pointerEvents: 'none',
        overflow: 'hidden',
      }}
    >
      <AbsoluteFill
        style={{
          background: `radial-gradient(circle at 50% 50%, ${AGAP_COLORS.white} 0%, ${secondaryColor}66 52%, transparent 88%)`,
          opacity: flashOpacity,
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '50%',
          width: 1200,
          height: 1200,
          borderRadius: '50%',
          border: `10px solid ${tertiaryColor}`,
          boxShadow: `0 0 28px ${secondaryColor}88`,
          opacity: ringOpacity,
          transform: `translate(-50%, -50%) scale(${ringScale})`,
        }}
      />
    </AbsoluteFill>
  );
};

export type SceneTransitionVariant =
  | 'iris-expand'
  | 'whip-slide-left'
  | 'diagonal-shutter'
  | 'zoom-through'
  | 'whip-slide-up'
  | 'split-curtain'
  | 'shield-resolve';

export const TRANSITION_FRAMES = 10;

const cubicInOut = Easing.inOut(Easing.cubic);
const quartOut = Easing.bezier(0.25, 1, 0.5, 1);
const cubicOut = Easing.out(Easing.cubic);

/** Transform/opacity applied to an outgoing scene during its `TRANSITION_FRAMES` tail overlap. */
export function getOutgoingSceneStyle(
  variant: SceneTransitionVariant,
  localT: number,
): CSSProperties {
  const t = Math.max(0, Math.min(1, localT));

  switch (variant) {
    case 'whip-slide-left': {
      const p = cubicInOut(t);
      return {
        transform: `translate3d(${-p * 1920}px, 0, 0)`,
        willChange: 'transform',
      };
    }
    case 'whip-slide-up': {
      const p = cubicInOut(t);
      return {
        transform: `translate3d(0, ${-p * 1080}px, 0)`,
        willChange: 'transform',
      };
    }
    case 'zoom-through': {
      const p = quartOut(t);
      return {
        transform: `scale(${interpolate(p, [0, 1], [1, 1.18])})`,
        transformOrigin: '50% 50%',
        willChange: 'transform',
      };
    }
    case 'iris-expand': {
      const p = cubicInOut(t);
      return {
        transform: `scale(${interpolate(p, [0, 1], [1, 1.04])})`,
        transformOrigin: '50% 50%',
      };
    }
    case 'diagonal-shutter':
    case 'split-curtain':
    case 'shield-resolve': {
      const p = cubicInOut(t);
      return {
        transform: `scale(${interpolate(p, [0, 1], [1, 1.025])})`,
        transformOrigin: '50% 50%',
      };
    }
  }
}

/** Reveal mask/transform applied to an incoming scene during its first `TRANSITION_FRAMES`. */
export function getIncomingSceneStyle(
  variant: SceneTransitionVariant,
  localT: number,
): CSSProperties {
  if (localT >= 1) {
    return {};
  }
  const t = Math.max(0, localT);

  switch (variant) {
    case 'iris-expand': {
      const p = cubicInOut(t);
      const radius = p * 1140;
      return {
        clipPath: `circle(${radius.toFixed(1)}px at 960px 540px)`,
        willChange: 'clip-path',
      };
    }
    case 'whip-slide-left': {
      const p = cubicInOut(t);
      return {
        transform: `translate3d(${(1 - p) * 1920}px, 0, 0)`,
        willChange: 'transform',
      };
    }
    case 'diagonal-shutter': {
      const p = cubicInOut(t);
      const edgeX = interpolate(p, [0, 1], [-260, 2180]);
      const topX = (edgeX + 130).toFixed(1);
      const botX = (edgeX - 130).toFixed(1);
      return {
        clipPath: `polygon(-400px 0px, ${topX}px 0px, ${botX}px 1080px, -400px 1080px)`,
        willChange: 'clip-path',
      };
    }
    case 'zoom-through': {
      const p = quartOut(t);
      const opacity = interpolate(t, [0, 0.35], [0, 1], CLAMP);
      return {
        transform: `scale(${interpolate(p, [0, 1], [1.14, 1]).toFixed(4)})`,
        transformOrigin: '50% 50%',
        opacity,
        willChange: 'transform, opacity',
      };
    }
    case 'whip-slide-up': {
      const p = cubicInOut(t);
      return {
        transform: `translate3d(0, ${(1 - p) * 1080}px, 0)`,
        willChange: 'transform',
      };
    }
    case 'split-curtain': {
      const p = cubicInOut(t);
      const insetX = Math.max(0, 960 - p * 970);
      return {
        clipPath: `inset(0px ${insetX.toFixed(1)}px 0px ${insetX.toFixed(1)}px)`,
        willChange: 'clip-path',
      };
    }
    case 'shield-resolve': {
      const p = cubicOut(t);
      const radius = p * 1240;
      return {
        clipPath: `circle(${radius.toFixed(1)}px at 960px 365px)`,
        willChange: 'clip-path',
      };
    }
  }
}

export interface TransitionAccentOverlayProps {
  variant: SceneTransitionVariant;
  durationInFrames?: number;
  primaryColor: string;
  secondaryColor: string;
  zIndex?: number;
}

/**
 * Razor-thin leading-edge visual accent synchronized pixel-for-pixel with
 * `getIncomingSceneStyle` / `getOutgoingSceneStyle`, layered above HUD without blocking frames.
 */
export const TransitionAccentOverlay: React.FC<TransitionAccentOverlayProps> = ({
  variant,
  durationInFrames = TRANSITION_FRAMES,
  primaryColor,
  secondaryColor,
  zIndex = WIPE_Z_INDEX,
}) => {
  const frame = useCurrentFrame();
  const lastFrame = Math.max(1, durationInFrames - 1);

  if (frame < 0 || frame > lastFrame) {
    return null;
  }

  const t = Math.max(0, Math.min(1, frame / lastFrame));

  if (variant === 'iris-expand' || variant === 'shield-resolve') {
    const p = variant === 'iris-expand' ? cubicInOut(t) : cubicOut(t);
    const maxR = variant === 'iris-expand' ? 1140 : 1240;
    const cx = 960;
    const cy = variant === 'iris-expand' ? 540 : 365;
    const radius = p * maxR;
    const ringAlpha = interpolate(t, [0, 0.15, 0.78, 1], [0.4, 0.95, 0.75, 0], CLAMP);

    if (radius < 4 || ringAlpha <= 0.01) {
      return null;
    }

    return (
      <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
        <div
          style={{
            position: 'absolute',
            left: cx,
            top: cy,
            width: radius * 2,
            height: radius * 2,
            transform: 'translate(-50%, -50%)',
            borderRadius: '50%',
            border: `8px solid ${primaryColor}`,
            boxShadow: `0 0 24px ${secondaryColor}AA, inset 0 0 18px ${secondaryColor}66`,
            opacity: ringAlpha,
          }}
        />
      </AbsoluteFill>
    );
  }

  if (variant === 'whip-slide-left') {
    const p = cubicInOut(t);
    const seamX = (1 - p) * 1920;
    const edgeAlpha = interpolate(t, [0, 0.1, 0.88, 1], [0.5, 1, 1, 0], CLAMP);

    return (
      <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
        <div
          style={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            left: seamX - 24,
            width: 48,
            background: `linear-gradient(90deg, transparent 0%, ${secondaryColor}88 50%, transparent 100%)`,
            opacity: edgeAlpha,
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            left: seamX - 8,
            width: 16,
            background: `linear-gradient(90deg, ${primaryColor} 0%, ${secondaryColor} 100%)`,
            boxShadow: `0 0 22px ${secondaryColor}99`,
            opacity: edgeAlpha,
          }}
        />
      </AbsoluteFill>
    );
  }

  if (variant === 'whip-slide-up') {
    const p = cubicInOut(t);
    const seamY = (1 - p) * 1080;
    const edgeAlpha = interpolate(t, [0, 0.1, 0.88, 1], [0.5, 1, 1, 0], CLAMP);

    return (
      <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
        <div
          style={{
            position: 'absolute',
            left: 0,
            right: 0,
            top: seamY - 22,
            height: 44,
            background: `linear-gradient(180deg, transparent 0%, ${secondaryColor}88 50%, transparent 100%)`,
            opacity: edgeAlpha,
          }}
        />
        <div
          style={{
            position: 'absolute',
            left: 0,
            right: 0,
            top: seamY - 7,
            height: 14,
            background: `linear-gradient(180deg, ${primaryColor} 0%, ${secondaryColor} 100%)`,
            boxShadow: `0 0 20px ${secondaryColor}99`,
            opacity: edgeAlpha,
          }}
        />
      </AbsoluteFill>
    );
  }

  if (variant === 'diagonal-shutter') {
    const p = cubicInOut(t);
    const edgeX = interpolate(p, [0, 1], [-260, 2180]);
    const topX = edgeX + 130;
    const botX = edgeX - 130;
    const lineAlpha = interpolate(t, [0, 0.1, 0.9, 1], [0.4, 1, 1, 0], CLAMP);

    return (
      <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
        <svg
          viewBox="0 0 1920 1080"
          style={{position: 'absolute', inset: 0, width: '100%', height: '100%', opacity: lineAlpha}}
        >
          <line
            x1={topX}
            y1={-20}
            x2={botX}
            y2={1100}
            stroke={primaryColor}
            strokeWidth={16}
            strokeLinecap="round"
          />
          <line
            x1={topX + 7}
            y1={-20}
            x2={botX + 7}
            y2={1100}
            stroke={secondaryColor}
            strokeWidth={5}
            strokeLinecap="round"
          />
        </svg>
      </AbsoluteFill>
    );
  }

  if (variant === 'split-curtain') {
    const p = cubicInOut(t);
    const halfW = p * 970;
    const leftX = 960 - halfW;
    const rightX = 960 + halfW;
    const barAlpha = interpolate(t, [0, 0.1, 0.85, 1], [0.4, 1, 0.85, 0], CLAMP);

    return (
      <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
        <div
          style={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            left: leftX - 4,
            width: 8,
            background: `linear-gradient(180deg, ${secondaryColor} 0%, ${primaryColor} 50%, ${secondaryColor} 100%)`,
            boxShadow: `0 0 18px ${primaryColor}AA`,
            opacity: barAlpha,
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: 0,
            bottom: 0,
            left: rightX - 4,
            width: 8,
            background: `linear-gradient(180deg, ${secondaryColor} 0%, ${primaryColor} 50%, ${secondaryColor} 100%)`,
            boxShadow: `0 0 18px ${primaryColor}AA`,
            opacity: barAlpha,
          }}
        />
      </AbsoluteFill>
    );
  }

  // variant === 'zoom-through'
  const flashOpacity = interpolate(t, [0, 0.2, 0.65, 1], [0, 0.46, 0.06, 0], CLAMP);
  const ringScale = interpolate(quartOut(t), [0, 1], [0.35, 1.9], CLAMP);
  const ringOpacity = interpolate(t, [0, 0.15, 0.75, 1], [0, 0.85, 0.25, 0], CLAMP);

  return (
    <AbsoluteFill style={{zIndex, pointerEvents: 'none', overflow: 'hidden'}}>
      <AbsoluteFill
        style={{
          background: `radial-gradient(circle at 50% 50%, ${secondaryColor}CC 0%, ${primaryColor}55 48%, transparent 86%)`,
          opacity: flashOpacity,
        }}
      />
      <div
        style={{
          position: 'absolute',
          left: '50%',
          top: '50%',
          width: 1100,
          height: 1100,
          borderRadius: '50%',
          border: `6px solid ${secondaryColor}`,
          boxShadow: `0 0 24px ${primaryColor}99`,
          opacity: ringOpacity,
          transform: `translate(-50%, -50%) scale(${ringScale})`,
        }}
      />
    </AbsoluteFill>
  );
};
