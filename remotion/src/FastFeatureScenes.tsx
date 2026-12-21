import type {CSSProperties, ReactNode} from 'react';
import {
  AbsoluteFill,
  Easing,
  Img,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import {
  AGAP_COLORS,
  DynamicGridBackground,
  EnergyBadge,
  HighlightSweep,
  KineticWordSlam,
  PUNCH_SPRING,
  RhythmicCounter,
  SAFE_ZONE,
  SNAPPY_SPRING,
  ShockwaveRing,
  SplitMaskReveal,
  beatPulse,
} from './FastMotionKit';

const FONT_STACK = 'LT, Arial, sans-serif';
const MONO_STACK = 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace';

const CLAMP = {
  extrapolateLeft: 'clamp',
  extrapolateRight: 'clamp',
} as const;

const SafeFrame: React.FC<{children: ReactNode; style?: CSSProperties}> = ({
  children,
  style,
}) => (
  <div
    style={{
      position: 'absolute',
      left: SAFE_ZONE.left,
      top: SAFE_ZONE.top,
      width: SAFE_ZONE.width,
      height: SAFE_ZONE.height,
      padding: '20px 24px',
      fontFamily: FONT_STACK,
      overflow: 'hidden',
      ...style,
    }}
  >
    {children}
  </div>
);

const PACKET_SEGMENTS = [
  {label: 'HDR', bytes: 1, color: '#0F1B1F'},
  {label: 'META', bytes: 1, color: '#2A3A40'},
  {label: 'TOKEN', bytes: 6, color: AGAP_COLORS.teal},
  {label: 'LAT', bytes: 4, color: AGAP_COLORS.terracotta},
  {label: 'LON', bytes: 4, color: AGAP_COLORS.terracottaDark},
  {label: 'ACC', bytes: 1, color: '#A86F00'},
  {label: 'TIME', bytes: 2, color: AGAP_COLORS.amber},
  {label: 'CRC-16', bytes: 2, color: AGAP_COLORS.muted},
] as const;

const EMERGENCY_TYPES = [
  {label: 'MEDICAL', accent: AGAP_COLORS.teal, delay: 48},
  {label: 'ACCIDENT', accent: AGAP_COLORS.amber, delay: 57},
  {label: 'FIRE', accent: AGAP_COLORS.terracotta, delay: 66},
  {label: 'DISASTER', accent: '#6D4AFF', delay: 75},
  {label: 'CRIME', accent: '#D9483B', delay: 84},
] as const;

const STATUS_TIMELINE = [
  {
    step: '01',
    code: 'STATUS_1',
    title: 'SOS RECEIVED',
    detail: 'Gateway verifies CRC-16 & logs incident',
    accent: AGAP_COLORS.terracotta,
    delay: 24,
  },
  {
    step: '02',
    code: 'STATUS_2',
    title: 'HELP EN ROUTE',
    detail: '13-byte downward ACK hops back via BLE',
    accent: AGAP_COLORS.amber,
    delay: 42,
  },
  {
    step: '03',
    code: 'STATUS_3',
    title: 'ON SCENE',
    detail: 'Responder unit arrives at E7 coordinates',
    accent: AGAP_COLORS.teal,
    delay: 60,
  },
  {
    step: '04',
    code: 'STATUS_4',
    title: 'RESOLVED',
    detail: 'Terminal tombstone clears stale mesh packets',
    accent: '#1E825C',
    delay: 78,
  },
] as const;

/* -------------------------------------------------------------------------- */
/* Scene 1: Cold Open / Hook (96f, f=0..95, dark)                             */
/* -------------------------------------------------------------------------- */
export const ColdOpenHookScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const cardEnter = spring({
    frame: Math.max(0, frame - 6),
    fps,
    config: SNAPPY_SPRING,
  });
  const meshActive = frame >= 48;
  const riserProgress = interpolate(frame, [72, 95], [0, 1], {
    ...CLAMP,
    easing: Easing.out(Easing.cubic),
  });
  const pulse = beatPulse(frame);

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="dark" accentColor={AGAP_COLORS.terracotta} />

      <SafeFrame
        style={{
          display: 'grid',
          gridTemplateColumns: '1.15fr 0.85fr',
          gap: 44,
          alignItems: 'center',
        }}
      >
        {/* Left kinetic headline column */}
        <div style={{display: 'flex', flexDirection: 'column', gap: 22}}>
          <div>
            <EnergyBadge
              label="TYPHOON BLACKOUT · DEAD ZONE"
              delay={0}
              accentColor={AGAP_COLORS.terracotta}
              backgroundColor="rgba(255, 255, 255, 0.08)"
              textColor={AGAP_COLORS.white}
              borderColor="rgba(185, 51, 35, 0.7)"
              pulse
            />
          </div>

          <KineticWordSlam
            text="NO SIGNAL."
            delay={0}
            fontSize={144}
            color={AGAP_COLORS.white}
            letterSpacing="-0.05em"
            lineHeight={0.92}
          />

          <div style={{display: 'flex', flexWrap: 'wrap', gap: 12}}>
            {[
              {label: 'CELL TOWERS DOWN', delay: 20},
              {label: '₱0 PREPAID LOAD', delay: 24},
              {label: 'ZERO WI-FI', delay: 28},
            ].map((chip) => (
              <EnergyBadge
                key={chip.label}
                label={chip.label}
                delay={chip.delay}
                accentColor={AGAP_COLORS.terracotta}
                backgroundColor="rgba(185, 51, 35, 0.16)"
                textColor={AGAP_COLORS.terracottaTint}
                borderColor="rgba(185, 51, 35, 0.55)"
                style={{fontSize: 19, padding: '8px 16px'}}
              />
            ))}
          </div>

          <KineticWordSlam
            text="STILL HEARD."
            delay={48}
            fontSize={148}
            color={AGAP_COLORS.amber}
            letterSpacing="-0.05em"
            lineHeight={0.92}
          />

          <SplitMaskReveal delay={54} direction="up" duration={10}>
            <div
              style={{
                fontSize: 30,
                fontWeight: 600,
                color: '#DCE6E2',
                letterSpacing: '-0.02em',
              }}
            >
              Emergency alerts hop phone-to-phone until responders see you.
            </div>
          </SplitMaskReveal>
        </div>

        {/* Right telemetry status & tension riser */}
        <div
          style={{
            position: 'relative',
            display: 'flex',
            flexDirection: 'column',
            gap: 20,
            transform: `translate3d(0, ${interpolate(cardEnter, [0, 1], [28, 0])}px, 0) scale(${interpolate(cardEnter, [0, 1], [0.95, 1])})`,
            opacity: interpolate(frame, [4, 10], [0, 1], CLAMP),
          }}
        >
          <ShockwaveRing
            x={330}
            y={210}
            delay={48}
            duration={18}
            size={360}
            color={AGAP_COLORS.amber}
            strokeWidth={5}
          />

          <div
            style={{
              backgroundColor: 'rgba(15, 29, 27, 0.92)',
              border: `2px solid ${meshActive ? AGAP_COLORS.teal : 'rgba(185, 51, 35, 0.65)'}`,
              borderRadius: 28,
              padding: 32,
              boxShadow: '0 26px 64px rgba(0, 0, 0, 0.45)',
            }}
          >
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                marginBottom: 22,
              }}
            >
              <span
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 18,
                  fontWeight: 700,
                  letterSpacing: '0.1em',
                  color: '#9FB5AE',
                }}
              >
                CHANNEL MONITOR
              </span>
              <span
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 17,
                  fontWeight: 700,
                  padding: '6px 12px',
                  borderRadius: 999,
                  backgroundColor: meshActive
                    ? 'rgba(23, 110, 126, 0.25)'
                    : 'rgba(185, 51, 35, 0.22)',
                  color: meshActive ? '#8EE3EF' : '#FFB4A6',
                  border: `1px solid ${meshActive ? AGAP_COLORS.teal : AGAP_COLORS.terracotta}`,
                }}
              >
                {meshActive ? 'BLE FALLBACK ARMED' : 'NO CARRIER'}
              </span>
            </div>

            {/* Cellular bars */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '18px 20px',
                borderRadius: 18,
                backgroundColor: 'rgba(255,255,255,0.04)',
                border: '1px solid rgba(255,255,255,0.09)',
                marginBottom: 16,
              }}
            >
              <div>
                <div
                  style={{
                    fontSize: 16,
                    fontWeight: 700,
                    letterSpacing: '0.08em',
                    color: '#9FB5AE',
                  }}
                >
                  PRIMARY 4G / 5G / WI-FI
                </div>
                <div
                  style={{
                    fontSize: 32,
                    fontWeight: 700,
                    color: '#FFB4A6',
                    marginTop: 4,
                  }}
                >
                  UNREACHABLE
                </div>
              </div>
              <div style={{display: 'flex', gap: 6, alignItems: 'flex-end', height: 34}}>
                {[12, 18, 25, 32].map((h, i) => (
                  <div
                    key={h}
                    style={{
                      width: 10,
                      height: h,
                      borderRadius: 3,
                      backgroundColor:
                        i === 0 && frame % 16 < 8
                          ? AGAP_COLORS.terracotta
                          : 'rgba(255,255,255,0.14)',
                    }}
                  />
                ))}
              </div>
            </div>

            {/* BLE Mesh card */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '20px 22px',
                borderRadius: 18,
                backgroundColor: meshActive
                  ? 'rgba(23, 110, 126, 0.24)'
                  : 'rgba(255,255,255,0.04)',
                border: `2px solid ${meshActive ? AGAP_COLORS.amber : 'rgba(255,255,255,0.08)'}`,
                transform: meshActive ? `scale(${1 + pulse * 0.015})` : 'scale(1)',
              }}
            >
              <div>
                <div
                  style={{
                    fontSize: 16,
                    fontWeight: 700,
                    letterSpacing: '0.08em',
                    color: meshActive ? '#9CE4EE' : '#9FB5AE',
                  }}
                >
                  FAIL-SAFE BLE MESH
                </div>
                <div
                  style={{
                    fontSize: 34,
                    fontWeight: 700,
                    color: meshActive ? AGAP_COLORS.white : '#789088',
                    marginTop: 4,
                  }}
                >
                  {meshActive ? '21-BYTE SOS READY' : 'STANDBY...'}
                </div>
              </div>
              <div
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 22,
                  fontWeight: 700,
                  color: meshActive ? AGAP_COLORS.amber : '#667D75',
                }}
              >
                {meshActive ? '15 HOPS' : '--'}
              </div>
            </div>

            {/* Tension riser meter */}
            <div style={{marginTop: 22}}>
              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  fontFamily: MONO_STACK,
                  fontSize: 16,
                  fontWeight: 700,
                  color: frame >= 72 ? AGAP_COLORS.amber : '#8EA59D',
                  marginBottom: 8,
                }}
              >
                <span>MESH RELAY SURGE</span>
                <span>{Math.round(riserProgress * 100)}%</span>
              </div>
              <div
                style={{
                  height: 12,
                  borderRadius: 999,
                  backgroundColor: 'rgba(255,255,255,0.1)',
                  overflow: 'hidden',
                }}
              >
                <div
                  style={{
                    height: '100%',
                    width: `${Math.max(8, riserProgress * 100)}%`,
                    borderRadius: 999,
                    background: `linear-gradient(90deg, ${AGAP_COLORS.teal}, ${AGAP_COLORS.amber}, ${AGAP_COLORS.terracotta})`,
                  }}
                />
              </div>
            </div>
          </div>
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 2: Brand Drop (96f, f=96..191, light)                                */
/* -------------------------------------------------------------------------- */
export const BrandDropScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const logoPop = spring({
    frame,
    fps,
    config: PUNCH_SPRING,
  });
  const logoScale = interpolate(logoPop, [0, 1], [0.82, 1]);
  const logoOpacity = interpolate(frame, [0, 4], [0, 1], CLAMP);
  const riserWidth = interpolate(frame, [80, 95], [0, 100], CLAMP);

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="light" accentColor={AGAP_COLORS.teal} />

      <SafeFrame
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          gap: 24,
        }}
      >
        <ShockwaveRing
          x={SAFE_ZONE.width / 2}
          y={195}
          delay={0}
          duration={18}
          size={420}
          color={AGAP_COLORS.teal}
          strokeWidth={5}
        />

        {/* Shield + Multicolor Wordmark Lockup */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 28,
            padding: '20px 36px',
            borderRadius: 30,
            backgroundColor: AGAP_COLORS.white,
            border: `2px solid ${AGAP_COLORS.rule}`,
            boxShadow: '0 22px 54px rgba(23, 44, 41, 0.12)',
            transform: `scale(${logoScale})`,
            opacity: logoOpacity,
          }}
        >
          <Img
            src={staticFile('logos/agap-shield.png')}
            style={{width: 118, height: 118, objectFit: 'contain'}}
          />
          <Img
            src={staticFile('logos/agap-wordmark.png')}
            style={{width: 440, height: 110, objectFit: 'contain'}}
          />
        </div>

        <SplitMaskReveal delay={10} direction="up" duration={8}>
          <div
            style={{
              fontFamily: MONO_STACK,
              fontSize: 21,
              fontWeight: 700,
              letterSpacing: '0.12em',
              color: AGAP_COLORS.teal,
              textAlign: 'center',
            }}
          >
            ACCELERATED GEOLOCATION-BASED ASSISTANCE &amp; PROTECTION
          </div>
        </SplitMaskReveal>

        <KineticWordSlam
          text="Help is within reach."
          delay={24}
          fontSize={106}
          color={AGAP_COLORS.slate}
          align="center"
          letterSpacing="-0.045em"
        />

        <div style={{marginTop: -4}}>
          <HighlightSweep
            text="DUAL-CHANNEL EMERGENCY PLATFORM"
            delay={34}
            duration={10}
            highlightColor={AGAP_COLORS.teal}
            textColor={AGAP_COLORS.white}
            fontSize={28}
            padding="10px 26px"
          />
        </div>

        {/* Dual-channel cards on beat 48 & 60 */}
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: '1fr 1fr',
            gap: 28,
            width: '100%',
            maxWidth: 1320,
            marginTop: 6,
          }}
        >
          {[
            {
              tag: 'PRIMARY LANE · ONLINE',
              title: '4G / 5G / Wi-Fi Direct',
              desc: 'Instant SOS uplink straight to the Command Center when signal exists.',
              accent: AGAP_COLORS.teal,
              bg: AGAP_COLORS.tealTint,
              delay: 48,
            },
            {
              tag: 'FAIL-SAFE FALLBACK · OFFLINE',
              title: 'BLE Store-and-Forward Mesh',
              desc: '21-byte distress packets hop phone-to-phone up to 15 hops with ₱0 load.',
              accent: AGAP_COLORS.terracotta,
              bg: AGAP_COLORS.terracottaTint,
              delay: 60,
            },
          ].map((card) => {
            const pop = spring({
              frame: Math.max(0, frame - card.delay),
              fps,
              config: PUNCH_SPRING,
            });
            const vis = interpolate(frame, [card.delay, card.delay + 4], [0, 1], CLAMP);
            return (
              <div
                key={card.title}
                style={{
                  backgroundColor: AGAP_COLORS.white,
                  border: `2px solid ${card.accent}`,
                  borderRadius: 24,
                  padding: '24px 30px',
                  boxShadow: '0 14px 36px rgba(23, 44, 41, 0.08)',
                  opacity: frame < card.delay ? 0 : vis,
                  transform: `translate3d(0, ${interpolate(pop, [0, 1], [24, 0])}px, 0) scale(${interpolate(pop, [0, 1], [0.94, 1])})`,
                }}
              >
                <div
                  style={{
                    display: 'inline-block',
                    padding: '6px 14px',
                    borderRadius: 999,
                    backgroundColor: card.bg,
                    color: card.accent,
                    fontFamily: MONO_STACK,
                    fontSize: 16,
                    fontWeight: 700,
                    letterSpacing: '0.08em',
                  }}
                >
                  {card.tag}
                </div>
                <div
                  style={{
                    fontSize: 36,
                    fontWeight: 700,
                    color: AGAP_COLORS.slate,
                    letterSpacing: '-0.03em',
                    marginTop: 10,
                  }}
                >
                  {card.title}
                </div>
                <div
                  style={{
                    fontSize: 22,
                    color: AGAP_COLORS.muted,
                    marginTop: 6,
                    lineHeight: 1.35,
                  }}
                >
                  {card.desc}
                </div>
              </div>
            );
          })}
        </div>

        {/* Riser hairline at bottom of safe frame */}
        <div
          style={{
            width: 480,
            height: 6,
            borderRadius: 999,
            backgroundColor: AGAP_COLORS.rule,
            overflow: 'hidden',
          }}
        >
          <div
            style={{
              height: '100%',
              width: `${riserWidth}%`,
              backgroundColor: AGAP_COLORS.amber,
            }}
          />
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 3: Rapid Feature 1 — Drag-to-Confirm SOS (120f, f=192..311, dark)    */
/* -------------------------------------------------------------------------- */
export const FeatureDragSOSScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const phoneSpring = spring({
    frame,
    fps,
    config: SNAPPY_SPRING,
  });
  const phoneRotateY = interpolate(phoneSpring, [0, 1], [-26, -13]);
  const phoneTranslateX = interpolate(phoneSpring, [0, 1], [110, 0]);

  // Drag-to-confirm gesture completes cleanly at local frame 48
  const dragProgress = interpolate(frame, [20, 48], [0, 1], {
    ...CLAMP,
    easing: Easing.bezier(0.22, 1, 0.36, 1),
  });
  const confirmed = frame >= 48;
  const confirmPop = spring({
    frame: Math.max(0, frame - 48),
    fps,
    config: PUNCH_SPRING,
  });

  // Phone SOS dial center is roughly x=50%, y=46.5% of citizen-home.png;
  // Dragging upward toward Medical badge (~y=35%)
  const pointerTopPct = interpolate(dragProgress, [0, 1], [46.5, 35.5]);

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="dark" accentColor={AGAP_COLORS.terracotta} />

      <SafeFrame
        style={{
          display: 'grid',
          gridTemplateColumns: '1.15fr 0.85fr',
          gap: 36,
          alignItems: 'center',
        }}
      >
        {/* Left copy & 5 emergency badges */}
        <div style={{display: 'flex', flexDirection: 'column', gap: 22}}>
          <div>
            <EnergyBadge
              label="01 · CITIZEN ANDROID APP"
              delay={0}
              accentColor={AGAP_COLORS.terracotta}
              backgroundColor="rgba(255,255,255,0.08)"
              textColor={AGAP_COLORS.white}
              borderColor={AGAP_COLORS.terracotta}
            />
          </div>

          <KineticWordSlam
            text="DRAG TO SOS."
            delay={4}
            fontSize={122}
            color={AGAP_COLORS.white}
            letterSpacing="-0.05em"
          />

          <SplitMaskReveal delay={14} direction="up" duration={10}>
            <div
              style={{
                fontSize: 30,
                lineHeight: 1.35,
                color: '#D5E2DD',
                maxWidth: 820,
              }}
            >
              Protected drag-and-release avoids pocket misfires. AGAP attaches
              your GPS fix and emergency type automatically.
            </div>
          </SplitMaskReveal>

          <div>
            <HighlightSweep
              text="5 EMERGENCY CLASSIFICATIONS"
              delay={28}
              duration={10}
              highlightColor={AGAP_COLORS.amber}
              textColor={AGAP_COLORS.slate}
              fontSize={26}
              padding="8px 20px"
            />
          </div>

          <div
            style={{
              display: 'flex',
              flexWrap: 'wrap',
              gap: 14,
              maxWidth: 820,
            }}
          >
            {EMERGENCY_TYPES.map((item) => (
              <EnergyBadge
                key={item.label}
                label={item.label}
                delay={item.delay}
                accentColor={item.accent}
                backgroundColor={AGAP_COLORS.white}
                textColor={AGAP_COLORS.slate}
                borderColor={item.accent}
                pulse={item.label === 'MEDICAL'}
                style={{fontSize: 23, padding: '12px 22px'}}
              />
            ))}
          </div>

          {/* Drag confirmation status strip */}
          <div
            style={{
              marginTop: 6,
              padding: '20px 24px',
              borderRadius: 20,
              backgroundColor: confirmed
                ? 'rgba(23, 110, 126, 0.28)'
                : 'rgba(255, 255, 255, 0.06)',
              border: `2px solid ${confirmed ? AGAP_COLORS.teal : 'rgba(255,255,255,0.14)'}`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              maxWidth: 820,
            }}
          >
            <div>
              <div
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 16,
                  fontWeight: 700,
                  letterSpacing: '0.09em',
                  color: confirmed ? '#9AE5EF' : '#9EB3AC',
                }}
              >
                {confirmed ? 'SOS DISPATCHED · MEDICAL' : 'GESTURE GUARD ARMED'}
              </div>
              <div
                style={{
                  fontSize: 28,
                  fontWeight: 700,
                  color: AGAP_COLORS.white,
                  marginTop: 4,
                }}
              >
                {confirmed
                  ? 'E7 GPS + Type Sealed in 21 Bytes'
                  : 'Drag SOS puck onto category to send'}
              </div>
            </div>
            <div
              style={{
                fontFamily: MONO_STACK,
                fontSize: 22,
                fontWeight: 700,
                color: confirmed ? AGAP_COLORS.amber : '#7F958D',
              }}
            >
              {confirmed ? 'RELEASED' : `${Math.round(dragProgress * 100)}%`}
            </div>
          </div>
        </div>

        {/* Right tilted 3D phone mockup with citizen-home.png */}
        <div
          style={{
            position: 'relative',
            display: 'flex',
            justifyContent: 'center',
            alignItems: 'center',
            height: 780,
            perspective: 1200,
          }}
        >
          <ShockwaveRing
            x={330}
            y={300}
            delay={48}
            duration={18}
            size={360}
            color={AGAP_COLORS.amber}
            strokeWidth={5}
          />

          <div
            style={{
              position: 'relative',
              width: 344,
              padding: 10,
              borderRadius: 42,
              backgroundColor: '#0E1C1A',
              border: '3px solid #496159',
              boxShadow:
                '0 34px 70px rgba(0, 0, 0, 0.55), 0 0 0 2px rgba(242, 165, 64, 0.25)',
              transform: `translate3d(${phoneTranslateX}px, 0, 0) rotateY(${phoneRotateY}deg) rotateX(4deg)`,
              transformStyle: 'preserve-3d',
            }}
          >
            <div
              style={{
                position: 'relative',
                width: '100%',
                aspectRatio: '1344 / 2992',
                borderRadius: 32,
                overflow: 'hidden',
                backgroundColor: AGAP_COLORS.white,
              }}
            >
              <Img
                src={staticFile('product/citizen-home.png')}
                style={{width: '100%', height: '100%', objectFit: 'cover'}}
              />

              {/* Animated drag trail */}
              {dragProgress > 0.02 && (
                <div
                  style={{
                    position: 'absolute',
                    left: '50%',
                    top: `${pointerTopPct}%`,
                    height: `${Math.max(0, 46.5 - pointerTopPct)}%`,
                    width: 8,
                    transform: 'translateX(-50%)',
                    backgroundColor: AGAP_COLORS.amber,
                    borderRadius: 999,
                    border: '2px solid #FFFFFF',
                  }}
                />
              )}

              {/* Animated drag pointer */}
              <div
                style={{
                  position: 'absolute',
                  left: '50%',
                  top: `${pointerTopPct}%`,
                  width: 58,
                  height: 58,
                  transform: 'translate(-50%, -50%)',
                  borderRadius: '50%',
                  border: '4px solid #FFFFFF',
                  backgroundColor: confirmed
                    ? 'rgba(23, 110, 126, 0.85)'
                    : 'rgba(242, 165, 64, 0.55)',
                  boxShadow: '0 0 0 6px rgba(242, 165, 64, 0.45)',
                }}
              />

              {/* Release confirmation chip */}
              {confirmed && (
                <div
                  style={{
                    position: 'absolute',
                    left: '50%',
                    top: '25%',
                    transform: `translate(-50%, -50%) scale(${interpolate(confirmPop, [0, 1], [0.7, 1])})`,
                    backgroundColor: AGAP_COLORS.teal,
                    color: AGAP_COLORS.white,
                    border: '3px solid #FFFFFF',
                    borderRadius: 999,
                    padding: '8px 18px',
                    fontFamily: MONO_STACK,
                    fontSize: 16,
                    fontWeight: 700,
                    whiteSpace: 'nowrap',
                    boxShadow: '0 10px 24px rgba(0, 0, 0, 0.35)',
                  }}
                >
                  SOS CONFIRMED ✓
                </div>
              )}
            </div>
          </div>
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 4: Rapid Feature 2 — 21-Byte BLE Mesh (120f, f=312..431, light)      */
/* -------------------------------------------------------------------------- */
export const FeatureBleMeshScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const hopBeam1 = interpolate(frame, [28, 48], [0, 1], CLAMP);
  const hopBeam2 = interpolate(frame, [52, 72], [0, 1], CLAMP);
  const hopBeam3 = interpolate(frame, [76, 96], [0, 1], CLAMP);

  const nodes = [
    {title: 'CITIZEN SOS', sub: 'Origin Device', delay: 12, x: 180},
    {title: 'HOP 1 · RELAY', sub: 'Silent Background', delay: 48, x: 640},
    {title: 'HOP 2 · RELAY', sub: 'CRC-16 Verified', delay: 72, x: 1100},
    {title: 'GATEWAY -> DISPATCH', sub: 'Command Center', delay: 96, x: 1520},
  ] as const;

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="light" accentColor={AGAP_COLORS.teal} />

      <SafeFrame
        style={{
          display: 'flex',
          flexDirection: 'column',
          justifyContent: 'space-between',
          gap: 20,
        }}
      >
        {/* Top Row: Headline + 3 RhythmicCounters */}
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'flex-start',
            gap: 28,
          }}
        >
          <div style={{display: 'flex', flexDirection: 'column', gap: 12}}>
            <div>
              <EnergyBadge
                label="02 · 21-BYTE BLE MESH PROTOCOL V2"
                delay={0}
                accentColor={AGAP_COLORS.teal}
              />
            </div>
            <KineticWordSlam
              text="21-BYTE RELAY."
              delay={4}
              fontSize={96}
              color={AGAP_COLORS.slate}
              letterSpacing="-0.045em"
            />
          </div>

          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(3, auto)',
              gap: 20,
              padding: '20px 28px',
              borderRadius: 24,
              backgroundColor: AGAP_COLORS.white,
              border: `2px solid ${AGAP_COLORS.rule}`,
              boxShadow: '0 14px 34px rgba(23, 44, 41, 0.08)',
            }}
          >
            <RhythmicCounter
              to={21}
              delay={24}
              duration={12}
              suffix=" B"
              color={AGAP_COLORS.terracotta}
              fontSize={64}
              label="SOS PACKET"
            />
            <RhythmicCounter
              to={15}
              delay={28}
              duration={12}
              suffix=" HOPS"
              color={AGAP_COLORS.teal}
              fontSize={64}
              label="2H TTL"
            />
            <RhythmicCounter
              from={0}
              to={0}
              delay={32}
              duration={10}
              prefix="₱"
              suffix=" LOAD"
              color={AGAP_COLORS.slate}
              fontSize={64}
              label="OFFLINE COST"
            />
          </div>
        </div>

        {/* Middle Row: 21-byte packet bar */}
        <div
          style={{
            backgroundColor: AGAP_COLORS.white,
            border: `2px solid ${AGAP_COLORS.rule}`,
            borderRadius: 24,
            padding: '22px 26px',
            boxShadow: '0 12px 28px rgba(23, 44, 41, 0.06)',
          }}
        >
          <div
            style={{
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              marginBottom: 14,
            }}
          >
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 19,
                fontWeight: 700,
                color: AGAP_COLORS.slate,
                letterSpacing: '0.06em',
              }}
            >
              BLE ADVERTISING PAYLOAD · 21 BYTES TOTAL
            </span>
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 18,
                fontWeight: 700,
                color: AGAP_COLORS.teal,
              }}
            >
              HDR · META · TOKEN · LAT · LON · ACC · TIME · CRC-16
            </span>
          </div>

          <div
            style={{
              display: 'grid',
              gridTemplateColumns: '1fr 1fr 6fr 4fr 4fr 1fr 2fr 2fr',
              gap: 6,
            }}
          >
            {PACKET_SEGMENTS.map((seg, idx) => {
              const segDelay = 10 + idx * 2;
              const segSpring = spring({
                frame: Math.max(0, frame - segDelay),
                fps,
                config: PUNCH_SPRING,
              });
              const segVis = interpolate(frame, [segDelay, segDelay + 3], [0, 1], CLAMP);

              return (
                <div
                  key={seg.label}
                  style={{
                    backgroundColor: seg.color,
                    color: AGAP_COLORS.white,
                    borderRadius: 12,
                    padding: '14px 6px',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    opacity: frame < segDelay ? 0 : segVis,
                    transform: `scaleY(${interpolate(segSpring, [0, 1], [0.5, 1])})`,
                    transformOrigin: 'bottom center',
                  }}
                >
                  <span
                    style={{
                      fontFamily: MONO_STACK,
                      fontSize: seg.bytes === 1 ? 15 : 19,
                      fontWeight: 700,
                      letterSpacing: '0.02em',
                    }}
                  >
                    {seg.label}
                  </span>
                  <span
                    style={{
                      fontFamily: MONO_STACK,
                      fontSize: 14,
                      opacity: 0.85,
                      marginTop: 2,
                    }}
                  >
                    {seg.bytes}B
                  </span>
                </div>
              );
            })}
          </div>
        </div>

        {/* Bottom Row: Multi-hop node relay & ShockwaveRings */}
        <div
          style={{
            position: 'relative',
            height: 290,
            borderRadius: 26,
            backgroundColor: AGAP_COLORS.slate,
            padding: '28px 32px',
            overflow: 'hidden',
            boxShadow: '0 20px 48px rgba(23, 44, 41, 0.22)',
          }}
        >
          <div
            style={{
              fontFamily: MONO_STACK,
              fontSize: 17,
              fontWeight: 700,
              color: '#9CDCE6',
              letterSpacing: '0.09em',
            }}
          >
            STORE-AND-FORWARD MULTI-HOP MESH · ANONYMOUS 6-BYTE TOKEN
          </div>

          {/* Connecting lines between nodes */}
          <svg
            width={1680}
            height={140}
            viewBox="0 0 1680 140"
            style={{position: 'absolute', left: 0, top: 82, pointerEvents: 'none'}}
          >
            {[
              {x1: 210, x2: 610, p: hopBeam1},
              {x1: 670, x2: 1070, p: hopBeam2},
              {x1: 1130, x2: 1490, p: hopBeam3},
            ].map((link, idx) => {
              const width = (link.x2 - link.x1) * link.p;
              return (
                <g key={idx}>
                  <line
                    x1={link.x1}
                    y1={50}
                    x2={link.x2}
                    y2={50}
                    stroke="rgba(255,255,255,0.16)"
                    strokeWidth={6}
                    strokeDasharray="10 8"
                  />
                  {link.p > 0 && (
                    <line
                      x1={link.x1}
                      y1={50}
                      x2={link.x1 + width}
                      y2={50}
                      stroke={idx === 2 ? AGAP_COLORS.amber : AGAP_COLORS.teal}
                      strokeWidth={7}
                      strokeLinecap="round"
                    />
                  )}
                </g>
              );
            })}
          </svg>

          {/* ShockwaveRings on hop pings 48, 72, 96 */}
          <ShockwaveRing
            x={640}
            y={132}
            delay={48}
            duration={18}
            size={210}
            color={AGAP_COLORS.teal}
            strokeWidth={5}
          />
          <ShockwaveRing
            x={1100}
            y={132}
            delay={72}
            duration={18}
            size={210}
            color={AGAP_COLORS.teal}
            strokeWidth={5}
          />
          <ShockwaveRing
            x={1520}
            y={132}
            delay={96}
            duration={18}
            size={240}
            color={AGAP_COLORS.amber}
            strokeWidth={6}
          />

          {/* Nodes */}
          {nodes.map((node, idx) => {
            const reached = frame >= node.delay;
            const nodePop = spring({
              frame: Math.max(0, frame - node.delay),
              fps,
              config: PUNCH_SPRING,
            });
            const isGateway = idx === 3;
            const badgeColor =
              idx === 0
                ? AGAP_COLORS.terracotta
                : isGateway
                  ? AGAP_COLORS.amber
                  : AGAP_COLORS.teal;

            return (
              <div
                key={node.title}
                style={{
                  position: 'absolute',
                  left: node.x,
                  top: 86,
                  transform: 'translateX(-50%)',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  width: 280,
                }}
              >
                <div
                  style={{
                    width: 86,
                    height: 86,
                    borderRadius: 24,
                    backgroundColor: reached ? badgeColor : '#203B36',
                    border: `3px solid ${reached ? '#FFFFFF' : 'rgba(255,255,255,0.22)'}`,
                    color: isGateway && reached ? AGAP_COLORS.slate : AGAP_COLORS.white,
                    display: 'grid',
                    placeItems: 'center',
                    fontFamily: MONO_STACK,
                    fontSize: 22,
                    fontWeight: 700,
                    transform: `scale(${reached ? interpolate(nodePop, [0, 1], [1.22, 1]) : 0.92})`,
                    boxShadow: reached ? `0 0 28px ${badgeColor}66` : 'none',
                  }}
                >
                  {idx === 0 ? 'SOS' : idx === 3 ? 'GW' : `H${idx}`}
                </div>
                <div
                  style={{
                    marginTop: 14,
                    fontSize: 22,
                    fontWeight: 700,
                    color: reached ? AGAP_COLORS.white : '#7C948D',
                    textAlign: 'center',
                  }}
                >
                  {node.title}
                </div>
                <div
                  style={{
                    fontFamily: MONO_STACK,
                    fontSize: 16,
                    fontWeight: 700,
                    color: reached ? '#9CDCE6' : '#5E756E',
                    marginTop: 3,
                  }}
                >
                  {node.sub}
                </div>
              </div>
            );
          })}
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 5: Rapid Feature 3 — Command Center & GIS (120f, f=432..551, dark)   */
/* -------------------------------------------------------------------------- */
export const FeatureCommandGisScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const card1Spring = spring({
    frame: Math.max(0, frame - 4),
    fps,
    config: SNAPPY_SPRING,
  });
  const card2Spring = spring({
    frame: Math.max(0, frame - 12),
    fps,
    config: SNAPPY_SPRING,
  });
  const gpsLocked = frame >= 36;

  const rescueUnits = [
    {label: 'AMBULANCE', unit: 'EMS-01 · 1.4 KM', delay: 60, accent: AGAP_COLORS.teal},
    {label: 'FIRE TRUCK', unit: 'BFP-02 · EN ROUTE', delay: 72, accent: AGAP_COLORS.terracotta},
    {label: 'RESCUE BOAT', unit: 'CDRRMO · STANDBY', delay: 84, accent: AGAP_COLORS.amber},
  ] as const;

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="dark" accentColor={AGAP_COLORS.teal} />

      <SafeFrame
        style={{
          display: 'grid',
          gridTemplateColumns: '0.78fr 1.22fr',
          gap: 36,
          alignItems: 'center',
        }}
      >
        {/* Left copy + GPS lock + rescue unit stamps */}
        <div style={{display: 'flex', flexDirection: 'column', gap: 20}}>
          <div>
            <EnergyBadge
              label="03 · COMMAND CENTER & GIS"
              delay={0}
              accentColor={AGAP_COLORS.teal}
              backgroundColor="rgba(255,255,255,0.08)"
              textColor={AGAP_COLORS.white}
              borderColor={AGAP_COLORS.teal}
            />
          </div>

          <KineticWordSlam
            text="LIVE GIS DISPATCH."
            delay={4}
            fontSize={90}
            color={AGAP_COLORS.white}
            letterSpacing="-0.045em"
            lineHeight={0.95}
          />

          <SplitMaskReveal delay={16} direction="up" duration={10}>
            <div style={{fontSize: 26, color: '#D3E1DC', lineHeight: 1.35}}>
              Verified dispatchers triage the incident queue, lock exact E7 GPS
              pins, and assign the nearest rescue unit.
            </div>
          </SplitMaskReveal>

          {/* GPS lock card at f=36 */}
          <div
            style={{
              padding: '18px 22px',
              borderRadius: 20,
              backgroundColor: gpsLocked
                ? 'rgba(23, 110, 126, 0.25)'
                : 'rgba(255,255,255,0.05)',
              border: `2px solid ${gpsLocked ? AGAP_COLORS.amber : 'rgba(255,255,255,0.14)'}`,
            }}
          >
            <div
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                fontFamily: MONO_STACK,
                fontSize: 16,
                fontWeight: 700,
                color: gpsLocked ? AGAP_COLORS.amber : '#90A79F',
              }}
            >
              <span>{gpsLocked ? 'GPS PIN LOCKED' : 'LOCATING...'}</span>
              <span>LEGAZPI CITY · ALBAY</span>
            </div>
            <div
              style={{
                fontFamily: MONO_STACK,
                fontSize: 24,
                fontWeight: 700,
                color: AGAP_COLORS.white,
                marginTop: 6,
              }}
            >
              13.13910° N, 123.74380° E
            </div>
          </div>

          {/* Rescue unit stamps at 60, 72, 84 */}
          <div style={{display: 'flex', flexDirection: 'column', gap: 12}}>
            {rescueUnits.map((item) => {
              const pop = spring({
                frame: Math.max(0, frame - item.delay),
                fps,
                config: PUNCH_SPRING,
              });
              const vis = interpolate(frame, [item.delay, item.delay + 4], [0, 1], CLAMP);

              return (
                <div
                  key={item.label}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    padding: '14px 20px',
                    borderRadius: 18,
                    backgroundColor: AGAP_COLORS.white,
                    borderLeft: `8px solid ${item.accent}`,
                    boxShadow: '0 12px 28px rgba(0,0,0,0.28)',
                    opacity: frame < item.delay ? 0 : vis,
                    transform: `translate3d(${interpolate(pop, [0, 1], [-28, 0])}px, 0, 0) scale(${interpolate(pop, [0, 1], [0.94, 1])})`,
                  }}
                >
                  <div style={{display: 'flex', alignItems: 'center', gap: 14}}>
                    <span
                      style={{
                        width: 12,
                        height: 12,
                        borderRadius: '50%',
                        backgroundColor: item.accent,
                      }}
                    />
                    <span
                      style={{
                        fontSize: 25,
                        fontWeight: 700,
                        color: AGAP_COLORS.slate,
                        letterSpacing: '-0.02em',
                      }}
                    >
                      {item.label}
                    </span>
                  </div>
                  <span
                    style={{
                      fontFamily: MONO_STACK,
                      fontSize: 17,
                      fontWeight: 700,
                      color: AGAP_COLORS.teal,
                    }}
                  >
                    {item.unit}
                  </span>
                </div>
              );
            })}
          </div>
        </div>

        {/* Right tilted 3D Command Center cards */}
        <div
          style={{
            position: 'relative',
            height: 790,
            perspective: 1400,
          }}
        >
          {/* Back card: command-overview.png (1440x1000) */}
          <div
            style={{
              position: 'absolute',
              left: 16,
              top: 12,
              width: 650,
              aspectRatio: '1440 / 1000',
              borderRadius: 22,
              overflow: 'hidden',
              border: '3px solid rgba(255,255,255,0.24)',
              backgroundColor: AGAP_COLORS.white,
              boxShadow: '0 28px 64px rgba(0, 0, 0, 0.45)',
              transform: `rotateY(-8deg) rotateX(3deg) translate3d(0, ${interpolate(card1Spring, [0, 1], [32, 0])}px, 0)`,
              opacity: interpolate(frame, [4, 10], [0, 1], CLAMP),
            }}
          >
            <Img
              src={staticFile('product/command-overview.png')}
              style={{width: '100%', height: '100%', objectFit: 'cover'}}
            />
          </div>

          {/* Front card: command-map.png (1440x1000) */}
          <div
            style={{
              position: 'absolute',
              right: 10,
              bottom: 16,
              width: 720,
              aspectRatio: '1440 / 1000',
              borderRadius: 24,
              overflow: 'hidden',
              border: `3px solid ${gpsLocked ? AGAP_COLORS.amber : '#FFFFFF'}`,
              backgroundColor: AGAP_COLORS.white,
              boxShadow: '0 34px 76px rgba(0, 0, 0, 0.6)',
              transform: `rotateY(-10deg) rotateX(3deg) translate3d(${interpolate(card2Spring, [0, 1], [60, 0])}px, 0, 0)`,
              opacity: interpolate(frame, [10, 16], [0, 1], CLAMP),
            }}
          >
            <Img
              src={staticFile('product/command-map.png')}
              style={{width: '100%', height: '100%', objectFit: 'cover'}}
            />
            {gpsLocked && (
              <div
                style={{
                  position: 'absolute',
                  left: '44%',
                  top: '58%',
                  transform: 'translate(-50%, -50%)',
                  padding: '6px 14px',
                  borderRadius: 999,
                  backgroundColor: AGAP_COLORS.terracotta,
                  color: AGAP_COLORS.white,
                  border: '2px solid #FFFFFF',
                  fontFamily: MONO_STACK,
                  fontSize: 15,
                  fontWeight: 700,
                  boxShadow: '0 8px 20px rgba(0,0,0,0.4)',
                }}
              >
                INC-106 · UNIT ASSIGNED
              </div>
            )}
          </div>

          <ShockwaveRing
            x={550}
            y={520}
            delay={36}
            duration={18}
            size={280}
            color={AGAP_COLORS.amber}
            strokeWidth={5}
          />
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 6: Rapid Feature 4 — 13-Byte Replies & Catalog (120f, light)         */
/* -------------------------------------------------------------------------- */
export const FeatureTwoWayRepliesScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  const englishFull = 'Help is on the way. Stay where it is safe.';
  const tagalogFull = 'Papunta na ang tulong. Manatili sa ligtas na lugar.';
  const bikolFull = 'Pasiring na an tabang. Magdanay sa ligtas na lugar.';

  const typingProgress = interpolate(frame, [60, 84], [0, 1], CLAMP);
  const enShown = englishFull.slice(0, Math.round(englishFull.length * typingProgress));
  const tlShown = tagalogFull.slice(0, Math.round(tagalogFull.length * typingProgress));
  const bclShown = bikolFull.slice(0, Math.round(bikolFull.length * typingProgress));

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="light" accentColor={AGAP_COLORS.teal} />

      <SafeFrame
        style={{
          display: 'flex',
          flexDirection: 'column',
          gap: 24,
        }}
      >
        {/* Header */}
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'flex-end',
          }}
        >
          <div style={{display: 'flex', flexDirection: 'column', gap: 12}}>
            <div>
              <EnergyBadge
                label="04 · TWO-WAY 13-BYTE REPLIES & OFFLINE CATALOG"
                delay={0}
                accentColor={AGAP_COLORS.teal}
              />
            </div>
            <KineticWordSlam
              text="HELP ANSWERS BACK."
              delay={4}
              fontSize={96}
              color={AGAP_COLORS.slate}
              letterSpacing="-0.045em"
            />
          </div>

          <div style={{display: 'flex', gap: 12}}>
            <EnergyBadge
              label="ADMIN-VERIFIED"
              delay={76}
              accentColor={AGAP_COLORS.teal}
              backgroundColor={AGAP_COLORS.tealTint}
              textColor={AGAP_COLORS.tealDark}
              style={{fontSize: 19, padding: '10px 18px'}}
            />
            <EnergyBadge
              label="CRC-16"
              delay={82}
              accentColor={AGAP_COLORS.terracotta}
              backgroundColor={AGAP_COLORS.terracottaTint}
              textColor={AGAP_COLORS.terracottaDark}
              style={{fontSize: 19, padding: '10px 18px'}}
            />
          </div>
        </div>

        {/* Two-column body */}
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: '1fr 1fr',
            gap: 32,
            flex: 1,
            alignItems: 'stretch',
          }}
        >
          {/* Left: 4 status pops */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
              gap: 14,
            }}
          >
            {STATUS_TIMELINE.map((st) => {
              const pop = spring({
                frame: Math.max(0, frame - st.delay),
                fps,
                config: PUNCH_SPRING,
              });
              const vis = interpolate(frame, [st.delay, st.delay + 4], [0, 1], CLAMP);

              return (
                <div
                  key={st.title}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 18,
                    padding: '20px 24px',
                    borderRadius: 22,
                    backgroundColor: AGAP_COLORS.white,
                    border: `2px solid ${frame >= st.delay ? st.accent : AGAP_COLORS.rule}`,
                    boxShadow: '0 10px 26px rgba(23, 44, 41, 0.08)',
                    opacity: frame < st.delay ? 0 : vis,
                    transform: `translate3d(${interpolate(pop, [0, 1], [-24, 0])}px, 0, 0) scale(${interpolate(pop, [0, 1], [0.94, 1])})`,
                  }}
                >
                  <div
                    style={{
                      width: 62,
                      height: 62,
                      borderRadius: 16,
                      backgroundColor: st.accent,
                      color: AGAP_COLORS.white,
                      display: 'grid',
                      placeItems: 'center',
                      fontFamily: MONO_STACK,
                      fontSize: 22,
                      fontWeight: 700,
                      flexShrink: 0,
                    }}
                  >
                    {st.step}
                  </div>
                  <div style={{flex: 1}}>
                    <div
                      style={{
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                      }}
                    >
                      <span
                        style={{
                          fontSize: 30,
                          fontWeight: 700,
                          color: AGAP_COLORS.slate,
                          letterSpacing: '-0.025em',
                        }}
                      >
                        {st.title}
                      </span>
                      <span
                        style={{
                          fontFamily: MONO_STACK,
                          fontSize: 15,
                          fontWeight: 700,
                          color: st.accent,
                        }}
                      >
                        {st.code}
                      </span>
                    </div>
                    <div
                      style={{
                        fontSize: 20,
                        color: AGAP_COLORS.muted,
                        marginTop: 4,
                      }}
                    >
                      {st.detail}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Right: Predefined Offline Catalog resolution */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
              padding: 32,
              borderRadius: 28,
              backgroundColor: AGAP_COLORS.slate,
              color: AGAP_COLORS.white,
              boxShadow: '0 22px 54px rgba(23, 44, 41, 0.22)',
            }}
          >
            <div>
              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                }}
              >
                <span
                  style={{
                    fontFamily: MONO_STACK,
                    fontSize: 17,
                    fontWeight: 700,
                    color: AGAP_COLORS.amber,
                    letterSpacing: '0.09em',
                  }}
                >
                  OFFLINE PREDEFINED CATALOG
                </span>
                <span
                  style={{
                    fontFamily: MONO_STACK,
                    fontSize: 16,
                    fontWeight: 700,
                    padding: '6px 12px',
                    borderRadius: 999,
                    backgroundColor: 'rgba(23, 110, 126, 0.3)',
                    color: '#9BE4EE',
                  }}
                >
                  13-BYTE PACKET
                </span>
              </div>

              <div
                style={{
                  fontSize: 40,
                  fontWeight: 700,
                  letterSpacing: '-0.03em',
                  marginTop: 14,
                }}
              >
                Bikol · Tagalog · English
              </div>
              <div
                style={{
                  fontSize: 22,
                  color: '#BDD0CA',
                  marginTop: 6,
                  lineHeight: 1.35,
                }}
              >
                Numeric codes resolve locally on-device — zero typing, zero
                internet required.
              </div>
            </div>

            {/* Live catalog resolution rows */}
            <div style={{display: 'flex', flexDirection: 'column', gap: 14}}>
              {[
                {lang: 'BIKOL', text: bclShown, accent: AGAP_COLORS.amber},
                {lang: 'TAGALOG', text: tlShown, accent: AGAP_COLORS.teal},
                {lang: 'ENGLISH', text: enShown, accent: AGAP_COLORS.terracotta},
              ].map((row) => (
                <div
                  key={row.lang}
                  style={{
                    padding: '16px 20px',
                    borderRadius: 16,
                    backgroundColor: 'rgba(255,255,255,0.06)',
                    borderLeft: `6px solid ${row.accent}`,
                  }}
                >
                  <div
                    style={{
                      fontFamily: MONO_STACK,
                      fontSize: 14,
                      fontWeight: 700,
                      color: row.accent,
                      letterSpacing: '0.08em',
                    }}
                  >
                    {row.lang}
                  </div>
                  <div
                    style={{
                      fontSize: 22,
                      fontWeight: 600,
                      color: AGAP_COLORS.white,
                      marginTop: 4,
                      minHeight: 30,
                    }}
                  >
                    {row.text || 'Resolving code 0x02...'}
                  </div>
                </div>
              ))}
            </div>

            <div
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                fontFamily: MONO_STACK,
                fontSize: 16,
                fontWeight: 700,
                color: '#9FB7B0',
                borderTop: '1px solid rgba(255,255,255,0.12)',
                paddingTop: 14,
              }}
            >
              <span>Admin-Verified · CRC-16</span>
              <span>1h ACK TTL · 15 HOPS</span>
            </div>
          </div>
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 7: Rapid Onboarding / Readiness Scene (96f, f=672..767, dark)        */
/* -------------------------------------------------------------------------- */
export const ReadinessStepsScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const pulse = beatPulse(frame);

  const steps = [
    {
      num: '01',
      tag: 'INSTALL',
      title: 'INSTALL APK',
      sub: 'Sideload directly on Android 9.0+ or share phone-to-phone.',
      spec: 'AGAP.APK · ZERO STORE NEEDED',
      accent: AGAP_COLORS.terracotta,
      accentGlow: 'rgba(185, 51, 35, 0.28)',
      delay: 12,
    },
    {
      num: '02',
      tag: 'VERIFY',
      title: 'VERIFY ACCOUNT',
      sub: 'Admin verification gateway keeps responder telemetry trusted.',
      spec: 'ADMIN VERIFICATION GATEWAY',
      accent: AGAP_COLORS.amber,
      accentGlow: 'rgba(242, 165, 64, 0.24)',
      delay: 36,
    },
    {
      num: '03',
      tag: 'ARMED',
      title: 'STAY READY OFFLINE',
      sub: 'Preloaded localized catalog, E7 GPS & silent BLE mesh relay.',
      spec: 'BIKOL · TAGALOG · ENGLISH',
      accent: AGAP_COLORS.teal,
      accentGlow: 'rgba(23, 110, 126, 0.28)',
      delay: 60,
    },
  ] as const;

  const activeCount = frame >= 60 ? 3 : frame >= 36 ? 2 : frame >= 12 ? 1 : 0;
  const conn1 = interpolate(frame, [24, 36], [0, 1], {
    ...CLAMP,
    easing: Easing.out(Easing.cubic),
  });
  const conn2 = interpolate(frame, [48, 60], [0, 1], {
    ...CLAMP,
    easing: Easing.out(Easing.cubic),
  });

  const stepCharge =
    interpolate(frame, [12, 24], [0, 28], CLAMP) +
    interpolate(frame, [36, 48], [0, 28], CLAMP) +
    interpolate(frame, [60, 72], [0, 29], CLAMP) +
    interpolate(frame, [72, 95], [0, 15], {
      ...CLAMP,
      easing: Easing.out(Easing.cubic),
    });
  const meshPct = Math.round(stepCharge);

  const installPct = Math.round(
    interpolate(frame, [14, 28], [0, 100], {
      ...CLAMP,
      easing: Easing.out(Easing.cubic),
    }),
  );
  const verifiedApproved = frame >= 44;
  const verifyFlip = spring({
    frame: Math.max(0, frame - 44),
    fps,
    config: PUNCH_SPRING,
  });

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="dark" accentColor={AGAP_COLORS.amber} />

      <SafeFrame
        style={{
          display: 'flex',
          flexDirection: 'column',
          justifyContent: 'center',
          gap: 22,
        }}
      >
        {/* Header Row (~124px) */}
        <div
          style={{
            display: 'flex',
            alignItems: 'flex-end',
            justifyContent: 'space-between',
            gap: 24,
          }}
        >
          <div style={{display: 'flex', flexDirection: 'column', gap: 12}}>
            <div>
              <EnergyBadge
                label="OFFLINE READINESS"
                delay={0}
                accentColor={AGAP_COLORS.amber}
                backgroundColor="rgba(255,255,255,0.08)"
                textColor={AGAP_COLORS.white}
                borderColor={AGAP_COLORS.amber}
              />
            </div>
            <KineticWordSlam
              text="THREE STEPS TO READY."
              delay={4}
              fontSize={80}
              color={AGAP_COLORS.white}
              letterSpacing="-0.045em"
            />
          </div>

          {/* Live Mesh Readiness Telemetry Pill */}
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 16,
              padding: '14px 22px',
              borderRadius: 18,
              backgroundColor: 'rgba(11, 24, 22, 0.88)',
              border: `1.5px solid ${
                activeCount === 3
                  ? 'rgba(23, 110, 126, 0.75)'
                  : 'rgba(255, 255, 255, 0.16)'
              }`,
              boxShadow:
                activeCount === 3
                  ? `0 0 24px rgba(23, 110, 126, ${(0.25 + pulse * 0.18).toFixed(2)})`
                  : '0 10px 26px rgba(0, 0, 0, 0.28)',
              marginBottom: 4,
              flexShrink: 0,
            }}
          >
            <span
              style={{
                width: 11,
                height: 11,
                borderRadius: '50%',
                backgroundColor:
                  activeCount === 3 ? '#2ED4B8' : AGAP_COLORS.amber,
                boxShadow: `0 0 ${Math.round(8 + pulse * 10)}px ${
                  activeCount === 3 ? '#2ED4B8' : AGAP_COLORS.amber
                }`,
                transform: `scale(${1 + pulse * 0.25})`,
              }}
            />
            <div style={{display: 'flex', flexDirection: 'column', gap: 4}}>
              <span
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 12,
                  fontWeight: 700,
                  letterSpacing: '0.1em',
                  color: '#8EA59D',
                }}
              >
                READINESS TELEMETRY
              </span>
              <span
                style={{
                  fontFamily: MONO_STACK,
                  fontSize: 18,
                  fontWeight: 700,
                  color: AGAP_COLORS.white,
                  letterSpacing: '0.04em',
                }}
              >
                {activeCount}/3 · {activeCount === 3 ? 'MESH ARMED' : 'STAGING'}
              </span>
            </div>
            <div style={{display: 'flex', gap: 6, marginLeft: 4}}>
              {[0, 1, 2].map((idx) => {
                const on = activeCount > idx;
                const segColor =
                  idx === 0
                    ? AGAP_COLORS.terracotta
                    : idx === 1
                      ? AGAP_COLORS.amber
                      : '#2ED4B8';
                return (
                  <span
                    key={idx}
                    style={{
                      width: 18,
                      height: 8,
                      borderRadius: 999,
                      backgroundColor: on ? segColor : 'rgba(255,255,255,0.14)',
                    }}
                  />
                );
              })}
            </div>
          </div>
        </div>

        {/* 5-Column Connected Dark-Glass Pipeline (492px) */}
        <div
          style={{
            height: 492,
            display: 'grid',
            gridTemplateColumns: '1fr 44px 1fr 44px 1fr',
            alignItems: 'center',
          }}
        >
          {steps.map((step, idx) => {
            const pop = spring({
              frame: Math.max(0, frame - step.delay),
              fps,
              config: PUNCH_SPRING,
            });
            const vis = interpolate(frame, [step.delay, step.delay + 4], [0, 1], CLAMP);
            const active = frame >= step.delay;
            const checkPop = spring({
              frame: Math.max(0, frame - (step.delay + 6)),
              fps,
              config: PUNCH_SPRING,
            });
            const checkVis = interpolate(
              frame,
              [step.delay + 6, step.delay + 9],
              [0, 1],
              CLAMP,
            );

            const connectorProgress = idx === 0 ? conn1 : idx === 1 ? conn2 : 0;
            const connectorFrom =
              idx === 0 ? AGAP_COLORS.terracotta : AGAP_COLORS.amber;
            const connectorTo =
              idx === 0 ? AGAP_COLORS.amber : AGAP_COLORS.teal;

            return (
              <div
                key={step.num}
                style={{
                  display: 'contents',
                }}
              >
                {/* Dark-Glass Elevated Card */}
                <div
                  style={{
                    position: 'relative',
                    height: 492,
                    borderRadius: 24,
                    padding: '24px 26px',
                    background:
                      'linear-gradient(160deg, rgba(20, 42, 38, 0.94) 0%, rgba(11, 24, 22, 0.98) 100%)',
                    border: `2px solid ${
                      active ? step.accent : 'rgba(255, 255, 255, 0.14)'
                    }`,
                    boxShadow: active
                      ? `0 22px 50px rgba(0, 0, 0, 0.42), 0 0 ${Math.round(18 + pulse * 14)}px ${step.accentGlow}`
                      : '0 16px 38px rgba(0, 0, 0, 0.3)',
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                    overflow: 'hidden',
                    opacity: active ? vis : 0,
                    transform: `translate3d(0, ${interpolate(pop, [0, 1], [30, 0])}px, 0) scale(${interpolate(pop, [0, 1], [0.93, 1])})`,
                  }}
                >
                  {/* Subtle top accent radial sheen */}
                  <div
                    style={{
                      position: 'absolute',
                      inset: 0,
                      background: `radial-gradient(circle at 20% 0%, ${step.accentGlow} 0%, transparent 56%)`,
                      pointerEvents: 'none',
                    }}
                  />

                  {/* Card Top Row: Step Pill + Animated Checkmark */}
                  <div
                    style={{
                      position: 'relative',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      height: 36,
                    }}
                  >
                    <div
                      style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        gap: 10,
                        padding: '6px 14px',
                        borderRadius: 999,
                        backgroundColor: 'rgba(255, 255, 255, 0.07)',
                        border: `1.5px solid ${step.accent}`,
                        fontFamily: MONO_STACK,
                        fontSize: 14,
                        fontWeight: 700,
                        letterSpacing: '0.09em',
                        color:
                          step.accent === AGAP_COLORS.amber
                            ? AGAP_COLORS.amber
                            : step.accent === AGAP_COLORS.teal
                              ? '#6CD4E6'
                              : '#FF8A7A',
                      }}
                    >
                      <span>{step.num}</span>
                      <span style={{opacity: 0.45}}>·</span>
                      <span>{step.tag}</span>
                    </div>

                    <div
                      style={{
                        width: 34,
                        height: 34,
                        borderRadius: '50%',
                        backgroundColor: step.accent,
                        color:
                          step.accent === AGAP_COLORS.amber
                            ? AGAP_COLORS.slate
                            : AGAP_COLORS.white,
                        display: 'grid',
                        placeItems: 'center',
                        fontSize: 18,
                        fontWeight: 700,
                        boxShadow: `0 0 14px ${step.accentGlow}`,
                        opacity: frame >= step.delay + 6 ? checkVis : 0,
                        transform: `scale(${interpolate(checkPop, [0, 1], [0.4, 1])})`,
                      }}
                    >
                      ✓
                    </div>
                  </div>

                  {/* Recessed Bespoke Micro-UI Panel (168px) */}
                  <div
                    style={{
                      position: 'relative',
                      height: 168,
                      borderRadius: 16,
                      padding: '16px 18px',
                      backgroundColor: 'rgba(6, 15, 13, 0.82)',
                      border: '1px solid rgba(255, 255, 255, 0.1)',
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'space-between',
                      overflow: 'hidden',
                    }}
                  >
                    {idx === 0 && (
                      <>
                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: 12,
                          }}
                        >
                          <div
                            style={{
                              display: 'flex',
                              alignItems: 'center',
                              gap: 12,
                            }}
                          >
                            <div
                              style={{
                                width: 44,
                                height: 44,
                                borderRadius: 12,
                                backgroundColor: 'rgba(185, 51, 35, 0.2)',
                                border: `1.5px solid ${AGAP_COLORS.terracotta}`,
                                display: 'grid',
                                placeItems: 'center',
                              }}
                            >
                              <svg width="24" height="24" viewBox="0 0 24 24" fill="none">
                                <rect
                                  x="6"
                                  y="2.5"
                                  width="12"
                                  height="19"
                                  rx="2.5"
                                  stroke="#FF8A7A"
                                  strokeWidth="2"
                                />
                                <path
                                  d="M12 7v7m0 0l-3-3m3 3l3-3"
                                  stroke="#FFFFFF"
                                  strokeWidth="2"
                                  strokeLinecap="round"
                                  strokeLinejoin="round"
                                />
                              </svg>
                            </div>
                            <div>
                              <div
                                style={{
                                  fontFamily: MONO_STACK,
                                  fontSize: 18,
                                  fontWeight: 700,
                                  color: AGAP_COLORS.white,
                                }}
                              >
                                AGAP.apk
                              </div>
                              <div
                                style={{
                                  fontFamily: MONO_STACK,
                                  fontSize: 13,
                                  color: '#9FB4AD',
                                  marginTop: 2,
                                }}
                              >
                                ANDROID 9.0+
                              </div>
                            </div>
                          </div>

                          <span
                            style={{
                              padding: '5px 10px',
                              borderRadius: 999,
                              backgroundColor: 'rgba(185, 51, 35, 0.22)',
                              border: '1px solid rgba(255, 138, 122, 0.45)',
                              fontFamily: MONO_STACK,
                              fontSize: 11,
                              fontWeight: 700,
                              color: '#FFB2A7',
                            }}
                          >
                            OFFLINE SHAREABLE
                          </span>
                        </div>

                        <div style={{display: 'flex', flexDirection: 'column', gap: 8}}>
                          <div
                            style={{
                              display: 'flex',
                              justifyContent: 'space-between',
                              fontFamily: MONO_STACK,
                              fontSize: 13,
                              fontWeight: 700,
                              color: '#D5E2DD',
                            }}
                          >
                            <span>PACKAGE INSTALL</span>
                            <span style={{color: '#FF8A7A'}}>{installPct}%</span>
                          </div>
                          <div
                            style={{
                              height: 10,
                              borderRadius: 999,
                              backgroundColor: 'rgba(255, 255, 255, 0.1)',
                              overflow: 'hidden',
                            }}
                          >
                            <div
                              style={{
                                height: '100%',
                                width: `${installPct}%`,
                                borderRadius: 999,
                                background: `linear-gradient(90deg, ${AGAP_COLORS.terracotta}, ${AGAP_COLORS.amber})`,
                              }}
                            />
                          </div>
                        </div>
                      </>
                    )}

                    {idx === 1 && (
                      <>
                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: 10,
                          }}
                        >
                          <div
                            style={{
                              display: 'flex',
                              alignItems: 'center',
                              gap: 12,
                            }}
                          >
                            <div
                              style={{
                                width: 44,
                                height: 44,
                                borderRadius: 12,
                                backgroundColor: 'rgba(242, 165, 64, 0.18)',
                                border: `1.5px solid ${AGAP_COLORS.amber}`,
                                display: 'grid',
                                placeItems: 'center',
                              }}
                            >
                              <svg width="24" height="24" viewBox="0 0 24 24" fill="none">
                                <path
                                  d="M12 2.5L4.5 5.8v5.7c0 4.8 3.2 9.1 7.5 10.5 4.3-1.4 7.5-5.7 7.5-10.5V5.8L12 2.5z"
                                  stroke={AGAP_COLORS.amber}
                                  strokeWidth="2"
                                />
                                <path
                                  d="M8.8 12.2l2.2 2.2 4.4-4.6"
                                  stroke="#FFFFFF"
                                  strokeWidth="2.1"
                                  strokeLinecap="round"
                                  strokeLinejoin="round"
                                />
                              </svg>
                            </div>
                            <div>
                              <div
                                style={{
                                  fontFamily: MONO_STACK,
                                  fontSize: 15,
                                  fontWeight: 700,
                                  color: AGAP_COLORS.white,
                                }}
                              >
                                CITIZEN · RESPONDER
                              </div>
                              <div
                                style={{
                                  fontFamily: MONO_STACK,
                                  fontSize: 12,
                                  color: '#9FB4AD',
                                  marginTop: 2,
                                }}
                              >
                                ACCOUNT ACCESS GATE
                              </div>
                            </div>
                          </div>
                        </div>

                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            padding: '12px 14px',
                            borderRadius: 12,
                            backgroundColor: verifiedApproved
                              ? 'rgba(46, 212, 184, 0.14)'
                              : 'rgba(242, 165, 64, 0.14)',
                            border: `1.5px solid ${
                              verifiedApproved ? '#2ED4B8' : AGAP_COLORS.amber
                            }`,
                            transform: `scale(${
                              verifiedApproved
                                ? interpolate(verifyFlip, [0, 1], [0.92, 1])
                                : 1
                            })`,
                          }}
                        >
                          <span
                            style={{
                              fontFamily: MONO_STACK,
                              fontSize: 15,
                              fontWeight: 700,
                              color: verifiedApproved
                                ? '#7EF2DD'
                                : AGAP_COLORS.amber,
                              letterSpacing: '0.04em',
                            }}
                          >
                            {verifiedApproved
                              ? 'is_verified = 1 · APPROVED'
                              : 'is_verified = 0 · PENDING'}
                          </span>
                          <span
                            style={{
                              width: 10,
                              height: 10,
                              borderRadius: '50%',
                              backgroundColor: verifiedApproved
                                ? '#2ED4B8'
                                : AGAP_COLORS.amber,
                            }}
                          />
                        </div>
                      </>
                    )}

                    {idx === 2 && (
                      <>
                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            gap: 14,
                          }}
                        >
                          <div
                            style={{
                              position: 'relative',
                              width: 50,
                              height: 50,
                              display: 'grid',
                              placeItems: 'center',
                              flexShrink: 0,
                            }}
                          >
                            <span
                              style={{
                                position: 'absolute',
                                inset: 0,
                                borderRadius: '50%',
                                border: '2px solid rgba(108, 212, 230, 0.55)',
                                transform: `scale(${0.92 + pulse * 0.18})`,
                                opacity: 0.45 + pulse * 0.45,
                              }}
                            />
                            <div
                              style={{
                                width: 40,
                                height: 40,
                                borderRadius: '50%',
                                backgroundColor: 'rgba(23, 110, 126, 0.35)',
                                border: '1.5px solid #6CD4E6',
                                display: 'grid',
                                placeItems: 'center',
                              }}
                            >
                              <svg width="22" height="22" viewBox="0 0 24 24" fill="none">
                                <path
                                  d="M6.5 6.5l11 11L12 22V2l5.5 4.5-11 11"
                                  stroke="#FFFFFF"
                                  strokeWidth="2"
                                  strokeLinecap="round"
                                  strokeLinejoin="round"
                                />
                              </svg>
                            </div>
                          </div>
                          <div>
                            <div
                              style={{
                                fontFamily: MONO_STACK,
                                fontSize: 16,
                                fontWeight: 700,
                                color: '#6CD4E6',
                              }}
                            >
                              MESH RELAY ARMED
                            </div>
                            <div
                              style={{
                                fontFamily: MONO_STACK,
                                fontSize: 13,
                                color: '#9FB4AD',
                                marginTop: 2,
                              }}
                            >
                              STORE & FORWARD · 15 HOPS
                            </div>
                          </div>
                        </div>

                        <div
                          style={{
                            display: 'grid',
                            gridTemplateColumns: 'repeat(3, 1fr)',
                            gap: 8,
                          }}
                        >
                          {[
                            {label: '21B BLE', at: 62},
                            {label: 'E7 GPS', at: 66},
                            {label: '3 LANGS', at: 70},
                          ].map((chip) => {
                            const lit = frame >= chip.at;
                            const chipPop = spring({
                              frame: Math.max(0, frame - chip.at),
                              fps,
                              config: PUNCH_SPRING,
                            });
                            return (
                              <div
                                key={chip.label}
                                style={{
                                  padding: '9px 6px',
                                  borderRadius: 10,
                                  textAlign: 'center',
                                  fontFamily: MONO_STACK,
                                  fontSize: 13,
                                  fontWeight: 700,
                                  backgroundColor: lit
                                    ? 'rgba(23, 110, 126, 0.34)'
                                    : 'rgba(255, 255, 255, 0.05)',
                                  border: `1.5px solid ${
                                    lit ? '#6CD4E6' : 'rgba(255, 255, 255, 0.14)'
                                  }`,
                                  color: lit ? AGAP_COLORS.white : '#79918A',
                                  transform: `scale(${
                                    lit ? interpolate(chipPop, [0, 1], [0.88, 1]) : 0.96
                                  })`,
                                }}
                              >
                                {chip.label}
                              </div>
                            );
                          })}
                        </div>
                      </>
                    )}
                  </div>

                  {/* Bold Title & 2-Line Supporting Copy */}
                  <div style={{position: 'relative'}}>
                    <div
                      style={{
                        fontSize: 34,
                        fontWeight: 700,
                        color: AGAP_COLORS.white,
                        letterSpacing: '-0.03em',
                        lineHeight: 1.08,
                      }}
                    >
                      {step.title}
                    </div>
                    <div
                      style={{
                        fontSize: 20,
                        color: '#B7CBC4',
                        marginTop: 10,
                        lineHeight: 1.38,
                      }}
                    >
                      {step.sub}
                    </div>
                  </div>

                  {/* Subtle Bottom Hairline Spec */}
                  <div
                    style={{
                      position: 'relative',
                      paddingTop: 12,
                      borderTop: '1px solid rgba(255, 255, 255, 0.1)',
                      fontFamily: MONO_STACK,
                      fontSize: 13,
                      fontWeight: 700,
                      letterSpacing: '0.08em',
                      color:
                        step.accent === AGAP_COLORS.amber
                          ? AGAP_COLORS.amber
                          : step.accent === AGAP_COLORS.teal
                            ? '#6CD4E6'
                            : '#FF9E90',
                    }}
                  >
                    {step.spec}
                  </div>
                </div>

                {/* Directional Animated Connector (Columns 2 & 4) */}
                {idx < 2 && (
                  <div
                    style={{
                      width: 44,
                      height: 40,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      position: 'relative',
                    }}
                  >
                    <div
                      style={{
                        width: 30,
                        height: 4,
                        borderRadius: 999,
                        backgroundColor: 'rgba(255, 255, 255, 0.14)',
                        overflow: 'hidden',
                        position: 'relative',
                      }}
                    >
                      <div
                        style={{
                          height: '100%',
                          width: `${Math.round(connectorProgress * 100)}%`,
                          background: `linear-gradient(90deg, ${connectorFrom}, ${connectorTo})`,
                        }}
                      />
                    </div>
                    <svg
                      width="14"
                      height="18"
                      viewBox="0 0 14 18"
                      fill="none"
                      style={{
                        marginLeft: -4,
                        opacity: 0.25 + connectorProgress * 0.75,
                      }}
                    >
                      <path
                        d="M3 3l7 6-7 6"
                        stroke={connectorProgress > 0.5 ? connectorTo : '#8EA59D'}
                        strokeWidth="2.8"
                        strokeLinecap="round"
                        strokeLinejoin="round"
                      />
                    </svg>
                  </div>
                )}
              </div>
            );
          })}
        </div>

        {/* Unclipped Bottom Mesh Charge Bar (64px) */}
        <div
          style={{
            height: 64,
            display: 'flex',
            alignItems: 'center',
            gap: 24,
            padding: '0 26px',
            borderRadius: 18,
            backgroundColor: 'rgba(11, 24, 22, 0.88)',
            border: '1.5px solid rgba(255, 255, 255, 0.16)',
            boxShadow: '0 10px 28px rgba(0, 0, 0, 0.28)',
          }}
        >
          <span
            style={{
              fontFamily: MONO_STACK,
              fontSize: 16,
              fontWeight: 700,
              color: AGAP_COLORS.amber,
              letterSpacing: '0.07em',
              whiteSpace: 'nowrap',
            }}
          >
            EVERY PHONE STRENGTHENS THE MESH
          </span>
          <div
            style={{
              flex: 1,
              height: 11,
              borderRadius: 999,
              backgroundColor: 'rgba(255, 255, 255, 0.12)',
              overflow: 'hidden',
            }}
          >
            <div
              style={{
                height: '100%',
                width: `${Math.max(4, meshPct)}%`,
                borderRadius: 999,
                background: `linear-gradient(90deg, ${AGAP_COLORS.terracotta}, ${AGAP_COLORS.amber}, #2ED4B8)`,
                boxShadow: '0 0 14px rgba(46, 212, 184, 0.45)',
              }}
            />
          </div>
          <span
            style={{
              fontFamily: MONO_STACK,
              fontSize: 15,
              fontWeight: 700,
              color: meshPct >= 85 ? '#7EF2DD' : AGAP_COLORS.white,
              letterSpacing: '0.06em',
              whiteSpace: 'nowrap',
            }}
          >
            {meshPct}% · {meshPct >= 85 ? 'MESH ARMED' : 'SYNCING'}
          </span>
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};

/* -------------------------------------------------------------------------- */
/* Scene 8: High-Contrast CTA Closer (96f, f=768..863, light, >=72f hold)     */
/* -------------------------------------------------------------------------- */
export const CtaCloserScene: React.FC = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();

  // All elements settle cleanly by frame 24 so frames 24..95 (72f = 2.40s) are a rock-steady hold
  const lockupPop = spring({
    frame,
    fps,
    config: SNAPPY_SPRING,
  });
  const ctaPop = spring({
    frame: Math.max(0, frame - 14),
    fps,
    config: PUNCH_SPRING,
  });
  const ctaOpacity = interpolate(frame, [14, 19], [0, 1], CLAMP);

  return (
    <AbsoluteFill>
      <DynamicGridBackground theme="light" accentColor={AGAP_COLORS.terracotta} />

      <SafeFrame
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          gap: 26,
        }}
      >
        <ShockwaveRing
          x={SAFE_ZONE.width / 2}
          y={200}
          delay={0}
          duration={18}
          size={440}
          color={AGAP_COLORS.terracotta}
          strokeWidth={5}
        />

        {/* Brand Lockup */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 24,
            padding: '18px 34px',
            borderRadius: 28,
            backgroundColor: AGAP_COLORS.white,
            border: `2px solid ${AGAP_COLORS.rule}`,
            boxShadow: '0 20px 50px rgba(23, 44, 41, 0.1)',
            transform: `scale(${interpolate(lockupPop, [0, 1], [0.88, 1])})`,
            opacity: interpolate(frame, [0, 4], [0, 1], CLAMP),
          }}
        >
          <Img
            src={staticFile('logos/agap-shield.png')}
            style={{width: 108, height: 108, objectFit: 'contain'}}
          />
          <Img
            src={staticFile('logos/agap-wordmark.png')}
            style={{width: 400, height: 100, objectFit: 'contain'}}
          />
        </div>

        <KineticWordSlam
          text="Install it before the storm."
          delay={4}
          fontSize={106}
          color={AGAP_COLORS.slate}
          align="center"
          letterSpacing="-0.048em"
        />

        <SplitMaskReveal delay={10} direction="up" duration={8}>
          <div
            style={{
              fontSize: 32,
              fontWeight: 600,
              color: AGAP_COLORS.muted,
              textAlign: 'center',
              letterSpacing: '-0.02em',
            }}
          >
            Every phone running AGAP makes the offline rescue network stronger.
          </div>
        </SplitMaskReveal>

        {/* Prominent Primary CTA Button */}
        <div
          style={{
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            gap: 18,
            marginTop: 6,
            opacity: frame < 14 ? 0 : ctaOpacity,
            transform: `scale(${interpolate(ctaPop, [0, 1], [0.88, 1])})`,
          }}
        >
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 18,
              padding: '24px 52px',
              borderRadius: 999,
              backgroundColor: AGAP_COLORS.terracotta,
              color: AGAP_COLORS.white,
              border: '4px solid #FFFFFF',
              fontSize: 40,
              fontWeight: 700,
              letterSpacing: '-0.02em',
              boxShadow:
                '0 20px 44px rgba(185, 51, 35, 0.38), 0 0 0 2px rgba(185, 51, 35, 0.25)',
            }}
          >
            <span>Get AGAP for Android</span>
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 22,
                padding: '6px 14px',
                borderRadius: 999,
                backgroundColor: 'rgba(255,255,255,0.2)',
              }}
            >
              AGAP.apk
            </span>
          </div>

          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 18,
              flexWrap: 'wrap',
              justifyContent: 'center',
            }}
          >
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 24,
                fontWeight: 700,
                color: AGAP_COLORS.slate,
                backgroundColor: AGAP_COLORS.white,
                border: `2px solid ${AGAP_COLORS.rule}`,
                padding: '10px 22px',
                borderRadius: 14,
              }}
            >
              github.com/james719-code/AGAP/releases
            </span>
            <span
              style={{
                fontFamily: MONO_STACK,
                fontSize: 22,
                fontWeight: 700,
                color: AGAP_COLORS.tealDark,
                backgroundColor: AGAP_COLORS.tealTint,
                border: `2px solid ${AGAP_COLORS.teal}`,
                padding: '10px 22px',
                borderRadius: 14,
              }}
            >
              Android 9.0+ · Offline BLE Mesh
            </span>
          </div>
        </div>

        {/* Palette accent bar */}
        <div style={{display: 'flex', gap: 10, marginTop: 4}}>
          {[
            AGAP_COLORS.terracotta,
            AGAP_COLORS.teal,
            AGAP_COLORS.amber,
            AGAP_COLORS.slate,
          ].map((c) => (
            <span
              key={c}
              style={{
                width: 48,
                height: 8,
                borderRadius: 999,
                backgroundColor: c,
              }}
            />
          ))}
        </div>
      </SafeFrame>
    </AbsoluteFill>
  );
};
