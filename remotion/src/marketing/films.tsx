import type {FC} from 'react';
import {Img, staticFile, useCurrentFrame} from 'remotion';
import {
  C, Camera, END_FRAMES, Film, GROUND, Ground, Hops, House, Person, Pop, type Pt, Rain, SignalBars, SosBadge, Tower, ease, mix, pop, ramp,
} from './kit';

/* 01 · Already know you: urgency and a clear checklist. */
const STEPS = ['Install the app', 'Get your account verified', 'Share it with family'];

const AlreadyKnowYou: FC = () => {
  const f = useCurrentFrame();
  const storm = Math.min(5, 1 + Math.max(0, f - 14) / 16);
  const drop = pop(f, 168);
  return <Film end={375} line="Install it before the storm." music="agap-kinetic-instrumental"
    beats={[
      {at: 0, lead: 'When storm signals go up,', punch: 'phone signals go down.', gap: 12},
      {at: 105, lead: 'You already know AGAP.', punch: 'Is it on your phone yet?'},
      {at: 210, lead: 'Three things to do', punch: 'while the sky is clear.', gap: 24},
    ]}
    sfx={[[30, 'pop'], [46, 'pop'], [62, 'pop'], [78, 'fail'], [174, 'thud'], [240, 'pop'], [270, 'pop'], [300, 'pop']]}>
    {f < 112 && <g opacity={1 - ramp(f, 100, 110)}>
      <Rain opacity={0.08 + 0.3 * ramp(f, 0, 80)}/>
      {[1, 2, 3, 4, 5].map((n) => {
        const on = ramp(storm, n - 1, n);
        const h = 90 + n * 118;
        return <g key={n}>
          <rect x={92 + (n - 1) * 88} y={GROUND - h * on} width={70} height={h * on} rx={10} fill={n > 3 ? C.terracotta : C.amber}/>
          {on > 0.6 && <text x={127 + (n - 1) * 88} y={GROUND - h * on + 56} textAnchor="middle" fontSize={44} fontWeight={700} fill={n > 3 ? C.white : C.slate}>{n}</text>}
        </g>;
      })}
      <text x={300} y={GROUND + 58} textAnchor="middle" fontSize={34} fontWeight={600} fill={C.muted}>Storm signal</text>
      <SignalBars x={600} y={GROUND} size={4.4} level={6 - storm - ramp(f, 78, 88)}/>
      <text x={800} y={GROUND + 58} textAnchor="middle" fontSize={34} fontWeight={600} fill={C.muted}>Phone signal</text>
    </g>}
    <Pop at={106} out={204} x={540} y={GROUND}>
      <PhoneFrame/>
      {Array.from({length: 12}, (_, i) => i !== 7 && (
        <rect key={i} x={338 + (i % 3) * 142} y={400 + Math.floor(i / 3) * 160} width={118} height={118} rx={28} fill={C.faint}/>
      ))}
      <rect x={480} y={720} width={118} height={118} rx={28} fill="none" stroke={C.terracotta} strokeWidth={5} strokeDasharray="14 10" strokeDashoffset={-f}/>
    </Pop>
    {f >= 168 && f < 216 && <g transform={`translate(539 ${mix(140, 779, drop)}) scale(${1 - ease(f, 204, 216)})`}>
      <rect x={-66} y={-66} width={132} height={132} rx={32} fill={C.white} stroke={C.terracotta} strokeWidth={5}/>
      <image href={staticFile('logos/agap-shield.png')} x={-54} y={-54} width={108} height={108}/>
    </g>}
    {f >= 204 && <g>
      <circle cx={860} cy={300} r={78 * pop(f, 206)} fill={C.amber}/>
      {STEPS.map((step, i) => {
        const at = 206 + i * 10, tick = pop(f, 240 + i * 30), y = 480 + i * 190;
        return <g key={step} transform={`translate(${(1 - ease(f, at, at + 16)) * -1100} 0)`}>
          <rect x={90} y={y} width={900} height={156} rx={32} fill={C.white} stroke={tick > 0 ? C.teal : C.rule} strokeWidth={4}/>
          <circle cx={178} cy={y + 78} r={42} fill="none" stroke={C.idle} strokeWidth={5}/>
          <g transform={`translate(178 ${y + 78}) scale(${tick})`}>
            <circle r={45} fill={C.teal}/>
            <path d="M-19 1L-5 15L21 -14" fill="none" stroke={C.white} strokeWidth={9} strokeLinecap="round" strokeLinejoin="round"/>
          </g>
          <text x={256} y={y + 95} fontSize={51} fontWeight={700} letterSpacing="-1.5" fill={C.slate}>{step}</text>
        </g>;
      })}
    </g>}
    <Ground/>
  </Film>;
};

const PhoneFrame: FC = () => <>
  <rect x={274} y={250} width={532} height={GROUND - 240} rx={60} fill={C.slate}/>
  <rect x={292} y={268} width={496} height={GROUND - 260} rx={44} fill={C.white}/>
  <rect x={470} y={288} width={140} height={26} rx={13} fill={C.slate}/>
</>;

/* 02 · Want a solution: show the promise working, end to end. */
const LINE: Pt[] = [[130, 740], [335, 740], [540, 740], [745, 740], [950, 740]];

const WantASolution: FC = () => {
  const f = useCurrentFrame();
  const drag = ease(f, 126, 156), sent = f >= 168;
  // Crop of the real SOS card: 1284 source pixels across, shown 496 wide.
  const k = 496 / 1284, cardTop = 440;
  const sosX = 292 + 640 * k, sosY = cardTop + 852 * k, helpY = cardTop + 508 * k;
  return <Film end={510} line="No signal. Still heard." music="agap-instrumental"
    beats={[
      {at: 0, lead: 'Send an SOS', punch: 'even with no signal.', gap: 10},
      {at: 90, lead: 'Drag toward', punch: 'the help you need.'},
      {at: 195, lead: 'Nearby AGAP phones', punch: 'pass it along.'},
      {at: 300, lead: 'Responders see', punch: 'what you need, and where.'},
      {at: 405, lead: 'Then their reply', punch: 'finds its way back.'},
    ]}
    sfx={[[126, 'pop'], [168, 'thud'], [234, 'hop'], [252, 'hop'], [270, 'hop'], [288, 'hop'], [330, 'pop'], [429, 'hop'], [441, 'hop'], [453, 'hop'], [465, 'chime']]}>
    <Pop at={-20} out={180} x={540} y={GROUND}>
      <PhoneFrame/>
      <SignalBars x={330} y={402} size={0.72} level={0} off={C.idle}/>
      <path d="M322 408L400 344" stroke={C.terracotta} strokeWidth={8} strokeLinecap="round"/>
      <text x={424} y={400} fontSize={36} fontWeight={700} fill={C.terracotta}>No signal</text>
      <foreignObject x={292} y={cardTop} width={496} height={600}>
        <div style={{position: 'relative', width: 496, height: 600, overflow: 'hidden'}}>
          <Img src={staticFile('product/citizen-home.png')} style={{position: 'absolute', width: 1344 * k, left: -30 * k, top: -540 * k, maxWidth: 'none'}}/>
        </div>
      </foreignObject>
      {f >= 100 && <g>
        <circle cx={sosX} cy={sosY} r={58} fill="#F6F7F5"/>
        <path d={`M${sosX} ${sosY}V${mix(sosY, helpY, drag)}`} stroke={C.teal} strokeWidth={14} strokeLinecap="round" opacity={0.35}/>
        <SosBadge x={sosX} y={mix(sosY, helpY, drag)} r={sent ? 54 + 14 * pop(f, 168) : 54 - 5 * ramp(f, 116, 124)} color={sent ? C.teal : C.terracotta} label={sent ? 'ok' : 'SOS'}/>
        {!sent && <circle cx={sosX + 18} cy={mix(sosY, helpY, drag) + 26} r={30} fill={C.slate} opacity={0.28 * ramp(f, 104, 114)}/>}
      </g>}
    </Pop>
    {f >= 186 && <g>
      {LINE.map(([x], i) => {
        const hit = f >= 216 + i * 18, back = f >= 417 + (4 - i) * 12;
        const last = i === 4;
        return <Pop key={x} at={188 + i * 4} x={x} y={GROUND}>
          {last
            ? <g>
              <rect x={x - 100} y={GROUND - 190} width={200} height={150} rx={14} fill={C.slate}/>
              <rect x={x - 89} y={GROUND - 179} width={178} height={128} rx={7} fill={f >= 288 ? C.tealTint : C.nightSoft}/>
              <path d={`M${x} ${GROUND - 42}V${GROUND}M${x - 44} ${GROUND - 4}H${x + 44}`} stroke={C.slate} strokeWidth={12}/>
            </g>
            : <Person x={x} h={300} color={back ? C.teal : i === 0 ? C.terracotta : hit ? C.amber : C.idle} head={hit || i === 0 ? C.slate : undefined} phone={hit ? C.amber : C.slate}/>}
        </Pop>;
      })}
      {f < 408 && <Hops points={LINE} start={216} label="SOS"/>}
      <Hops points={[...LINE].reverse()} start={417} per={12} color={C.teal} label="ok"/>
      <Pop at={318} out={400} x={950} y={650}>
        <g transform="translate(0 -70)">
        <rect x={350} y={330} width={640} height={310} rx={36} fill={C.white} stroke={C.rule} strokeWidth={4}/>
        <path d="M880 636L940 700L950 636Z" fill={C.white}/>
        <path d="M690 334H954A36 36 0 0 1 986 366V600A36 36 0 0 1 954 636H690Z" fill={C.tealTint}/>
        <path d="M690 450L986 410M690 560L986 520M790 334L830 636" stroke={C.white} strokeWidth={16}/>
        <path d="M838 545C790 480 782 462 782 438A56 56 0 0 1 894 438C894 462 886 480 838 545Z" fill={C.terracotta}/>
        <circle cx={838} cy={438} r={20} fill={C.white}/>
        <text x={394} y={418} fontSize={32} fontWeight={600} fill={C.muted}>New SOS</text>
        <text x={394} y={480} fontSize={56} fontWeight={700} letterSpacing="-2" fill={C.slate}>Medical</text>
        <text x={394} y={560} fontSize={32} fontWeight={600} fill={C.tealDark}>Location shared</text>
        </g>
      </Pop>
      <Pop at={467} x={140} y={650}>
        <g transform="translate(0 -90)">
        <rect x={80} y={530} width={520} height={150} rx={36} fill={C.teal}/><path d="M130 676L140 736L196 676Z" fill={C.teal}/>
        <text x={340} y={623} textAnchor="middle" fontSize={54} fontWeight={700} letterSpacing="-1.5" fill={C.white}>Help en route</text>
        </g>
      </Pop>
    </g>}
    <Ground/>
  </Film>;
};

/* 03 · Heard it before: explain the mechanism through bayanihan, then name it. */
const CARRIERS = [-190, -95, 0, 95, 190];
const RELAY: Pt[] = [[1610, 760], [1820, 760], [2030, 760], [2240, 760], [2470, 560]];

const Kubo: FC = () => <g>
  <path d="M-150 -60L-96 -196H96L150 -60Z" fill={C.amber}/>
  <path d="M-126 -96H126M-108 -140H108" stroke="#D98A25" strokeWidth={8}/>
  <rect x={-112} y={-60} width={224} height={92} fill="#E8D3A8"/>
  <rect x={-24} y={-44} width={48} height={76} fill={C.slate}/>
  <rect x={-86} y={-40} width={40} height={36} fill={C.slate}/><rect x={46} y={-40} width={40} height={36} fill={C.slate}/>
</g>;

const HeardItBefore: FC = () => {
  const f = useCurrentFrame();
  const fall = ramp(f, 108, 128) ** 2, dead = f >= 128;
  const carryX = mix(620, 1080, ramp(f, 165, 345));
  const swap = pop(f, 285), bob = Math.abs(Math.sin(f / 5)) * 8;
  const stop = f >= 345;
  return <Film end={585} line="Help, carried by neighbors." music="agap-kinetic-instrumental" musicFrom={480}
    beats={[
      {at: 0, lead: 'Every emergency app', punch: 'promises to help.', gap: 10},
      {at: 80, lead: 'But most need the one thing', punch: 'a storm takes first.'},
      {at: 170, lead: 'Long before cell towers,', punch: 'we had bayanihan.', gap: 26},
      {at: 270, lead: 'Neighbors carried', punch: 'what one person couldn’t.'},
      {at: 375, lead: 'Now your SOS', punch: 'travels the same way.'},
      {at: 480, lead: 'We call it', punch: 'the Bayanihan Relay.'},
    ]}
    sfx={[[126, 'thud'], [132, 'fail'], [285, 'pop'], [413, 'hop'], [431, 'hop'], [449, 'hop'], [467, 'chime'], [500, 'thud']]}>
    <Camera keys={[[0, 0, 1], [156, 850, 1], [366, 2050, 0.98], [480, 2050, 0.86]]}>
      <Ground/>
      {[-400, -210, -20].map((x, i) => <g key={x} transform={`translate(${x} ${GROUND})`}>
        <rect x={-76} y={-320} width={152} height={300} rx={26} fill={dead ? C.idle : C.slate}/>
        <rect x={-64} y={-306} width={128} height={272} rx={16} fill={dead ? C.faint : C.white}/>
        <path d="M0 -240L-40 -224V-180Q-36 -140 0 -122Q36 -140 40 -180V-224Z" fill={dead ? C.idle : [C.teal, C.amber, C.terracotta][i]}/>
        {dead ? <path d="M-15 -195L15 -165M15 -195L-15 -165" stroke={C.white} strokeWidth={9} strokeLinecap="round"/>
          : <path d="M-17 -182L-4 -168L19 -196" fill="none" stroke={C.white} strokeWidth={9} strokeLinecap="round" strokeLinejoin="round"/>}
      </g>)}
      <Tower x={330} h={620} fall={fall} live={1 - ramp(f, 100, 108)}/>
      {f > 140 && f < 420 && <g>
        {CARRIERS.map((dx, i) => <Person key={dx} x={carryX + dx} h={200} walk={!stop} armsUp color={i % 2 ? C.teal : C.slate} head={C.amber}/>)}
        <g transform={`translate(${carryX} ${GROUND - 212 - (stop ? 0 : bob)})`}>
          <rect x={-260} y={-6} width={520} height={14} rx={7} fill="#8A5A24"/>
          <g transform={`translate(0 -34) scale(${1.45 * (1 - ramp(f, 279, 288))})`}><Kubo/></g>
          {swap > 0 && <SosBadge x={0} y={-130} r={104 * swap}/>}
        </g>
      </g>}
      {RELAY.slice(0, 4).map(([x], i) => <Person key={x} x={x} h={290} phone={f >= 395 + i * 18 ? C.amber : C.slate}
        color={i === 0 ? C.terracotta : f >= 395 + i * 18 ? C.teal : C.idle} head={f >= 395 + i * 18 ? C.amber : C.idle}/>)}
      <Tower x={2470} h={540} live={ramp(f, 466, 476)} color={f >= 467 ? C.tealDark : C.idle}/>
      <Hops points={RELAY} start={395}/>
    </Camera>
  </Film>;
};

/* 04 · Only know the problem: describe it precisely, then offer the way out. */
const Bubble: FC<{at: number; y: number; w: number; text: string}> = ({at, y, w, text}) => {
  const f = useCurrentFrame();
  return <Pop at={at} x={760} y={y + 90}>
    <rect x={760 - w} y={y} width={w} height={96} rx={34} fill={f > at + 16 ? '#5C3630' : C.teal}/>
    <text x={760 - w / 2} y={y + 62} textAnchor="middle" fontSize={38} fontWeight={600} fill={C.white}>{text}</text>
    {f > at + 16 && <text x={756} y={y + 136} textAnchor="end" fontSize={29} fontWeight={700} fill="#FF9B8C">Not sent</text>}
  </Pop>;
};

const NEIGHBORS: Pt[] = [[250, 800], [560, 800], [870, 800], [1210, 640]];

const OnlyKnowTheProblem: FC = () => {
  const f = useCurrentFrame();
  const hope = ease(f, 372, 400), water = 860 - 70 * ramp(f, 0, 90) + Math.sin(f / 9) * 5;
  const flood = 34 + Math.sin(f / 10) * 4;
  const lit = (i: number) => f >= 414 + i * 26;
  return <Film dark end={588} line="Don’t face it unheard." music="agap-story-instrumental"
    background={`color-mix(in srgb, ${C.night}, #1B4A4C ${hope * 100}%)`}
    beats={[
      {at: 0, lead: '11:47 PM. The water', punch: 'is on the second step.', gap: 14},
      {at: 90, lead: 'You text your family.', punch: 'Not sent.', gap: 34},
      {at: 180, lead: 'You call for help.', punch: 'No service.', gap: 34},
      {at: 262, lead: 'The worst part is not knowing', punch: 'if anyone heard.', gap: 30},
      {at: 366, lead: 'But the phone next door', punch: 'could carry your SOS.'},
      {at: 470, lead: 'House to house,', punch: 'until one finds a signal.'},
    ]}
    sfx={[[116, 'fail'], [138, 'fail'], [160, 'fail'], [214, 'fail'], [414, 'pop'], [440, 'hop'], [466, 'hop'], [492, 'hop'], [520, 'chime']]}>
    {f < 92 && <g opacity={1 - ramp(f, 84, 92)}>
      <rect x={0} y={200} width={1080} height={GROUND - 200} fill="#16302C"/>
      <rect x={120} y={280} width={230} height={250} rx={8} fill="#0A1716"/>
      <svg x={120} y={280} width={230} height={250} viewBox="120 280 230 250"><Rain color="#8EBAC8" opacity={0.7}/></svg>
      <path d="M235 280V530M120 405H350" stroke="#29443F" strokeWidth={10}/>
      <path d={`M300 ${GROUND}V980H430V860H560V740H690V620H820V500H1080V${GROUND}Z`} fill="#3B5A54"/>
      <circle cx={940} cy={400} r={170} fill={C.amber} opacity={0.1}/>
      <Person x={930} y={500} h={210} color={C.terracotta} head={C.amber} phone={C.white}/>
      <path d={`M0 ${water}${Array.from({length: 9}, (_, i) => `Q${i * 120 + 30} ${water - 16 + Math.sin(f / 8 + i) * 8} ${i * 120 + 60} ${water}T${i * 120 + 120} ${water}`).join('')}V${GROUND}H0Z`} fill={C.teal} opacity={0.88}/>
    </g>}
    <Pop at={90} out={244} x={540} y={GROUND}>
      <rect x={264} y={230} width={552} height={GROUND - 220} rx={62} fill="#3B5A54"/>
      <rect x={282} y={248} width={516} height={GROUND - 240} rx={46} fill="#0A1716"/>
      <text x={328} y={322} fontSize={34} fontWeight={700} fill={C.white}>11:{f < 180 ? 48 : 52}</text>
      <text x={752} y={322} textAnchor="end" fontSize={32} fontWeight={700} fill="#FF9B8C">No service · {f < 180 ? 14 : 11}%</text>
      {f < 180 ? <>
        <Bubble at={100} y={400} w={390} text="Ma, tumataas na"/>
        <Bubble at={122} y={590} w={300} text="Nasaan kayo?"/>
        <Bubble at={144} y={780} w={440} text="Kailangan ng tulong"/>
      </> : <>
        <circle cx={540} cy={560} r={104} fill="#29443F"/>
        <Person x={540} y={626} h={130} color={C.idle}/>
        {f < 212 && [0, 1].map((i) => <circle key={i} cx={540} cy={560} r={110 + ((f * 2 + i * 34) % 68)} fill="none" stroke={C.idle} strokeWidth={4} opacity={0.4}/>)}
        <text x={540} y={760} textAnchor="middle" fontSize={46} fontWeight={700} fill={f < 212 ? C.white : '#FF9B8C'}>{f < 212 ? 'Calling…' : 'Call failed'}</text>
        <circle cx={540} cy={920} r={58} fill={C.terracotta}/>
        <path d="M514 930Q540 908 566 930" stroke={C.white} strokeWidth={15} strokeLinecap="round" fill="none"/>
      </>}
    </Pop>
    {f >= 254 && <g opacity={ramp(f, 254, 268)}>
      <Camera keys={[[0, 250, 1.7], [282, 560, 0.9], [448, 740, 0.86]]}>
        {[-370, -60, 250, 560, 870].map((x, i) => {
          const n = i - 2, on = n === 0 || (n > 0 && lit(n));
          return <House key={x} x={x} w={250} wall={on ? '#3F645D' : '#23403B'} roof={on ? (n === 0 ? C.terracotta : C.teal) : '#19322E'} window={on ? C.amber : '#132825'}/>;
        })}
        <Tower x={1210} h={440} live={ramp(f, 490, 502)} color={f >= 492 ? '#7FC5CE' : '#2F514B'}/>
        <rect x={-3000} y={GROUND - flood} width={9000} height={flood + 9} fill={C.teal}/>
        <Hops points={NEIGHBORS} start={414} per={26} color="#E2523F"/>
        <Pop at={520} x={250} y={760}>
          <rect x={150} y={540} width={420} height={128} rx={34} fill={C.white}/><path d="M225 664L250 720L290 664Z" fill={C.white}/>
          <text x={360} y={620} textAnchor="middle" fontSize={48} fontWeight={700} letterSpacing="-1" fill={C.tealDark}>SOS received</text>
        </Pop>
      </Camera>
      <Rain color="#8EBAC8" opacity={0.42 * (1 - hope * 0.6)}/>
    </g>}
    {f < 254 && <rect y={GROUND} width={1080} height={9} fill="#3B5A54"/>}
  </Film>;
};

/* 05 · Don't see a problem: no pitch, just the viewer's place in the chain. */
const GAP = 1160;
const CHAIN: Pt[] = [[2060, 850], [1840, 850], [1620, 850], [1400, 850]];
const REST: Pt[] = [[1400, 850], [GAP, 850], [920, 850], [640, 640]];
const ROWS = [0, 1, 2, 3];

const DontSeeAProblem: FC = () => {
  const f = useCurrentFrame();
  const filled = f >= 396;
  const reached = (x: number) => CHAIN.findIndex((p) => p[0] === x);
  const crowd = ease(f, 486, 500);
  return <Film end={600} line="Be the signal for your barangay." music="agap-story-instrumental" musicFrom={720} background="#CFDFE0"
    beats={[
      {at: 0, lead: 'You’re probably', punch: 'safe tonight.', gap: 10},
      {at: 84, lead: 'Someone a few streets away', punch: 'isn’t.', gap: 34},
      {at: 180, lead: 'With no signal, their SOS jumps', punch: 'from phone to phone.', gap: 24},
      {at: 285, lead: 'Until it reaches', punch: 'a gap.', gap: 26},
      {at: 378, lead: 'That gap', punch: 'is you.', gap: 18},
      {at: 486, lead: 'You don’t have to be a hero.', punch: 'Just be nearby.', gap: 34},
    ]}
    sfx={[[130, 'thud'], [214, 'hop'], [232, 'hop'], [250, 'hop'], [311, 'fail'], [396, 'thud'], [426, 'hop'], [444, 'hop'], [462, 'chime'], [500, 'pop']]}>
    <g opacity={1 - crowd}>
      <Rain opacity={0.28}/>
      <Camera keys={[[0, 0, 1.25], [90, 2060, 1.4], [186, 1730, 1.2], [258, GAP + 60, 1.4], [402, 920, 1.25]]}>
        <House x={0} w={520} wall="#E9DCC3" roof={C.teal} window={C.amber}/>
        <Person x={0} h={150} y={GROUND - 116} color={C.slate} head={C.slate}/>
        <rect x={-130} y={GROUND - 116} width={260} height={116} fill="#E9DCC3"/>
        {[2060, 1840, 1620, 1400].map((x) => {
          const i = reached(x), on = i === 0 ? f >= 130 : f >= 196 + i * 18;
          return <g key={x}>
            <House x={x + 90} w={210} wall={i === 0 ? '#F3D9D4' : C.faint} roof={i === 0 ? C.terracottaDark : C.idle} window={C.white}/>
            <Person x={x} h={210} color={i === 0 ? C.terracotta : on ? C.teal : C.idle} head={on ? C.amber : C.idle} phone={on ? C.amber : C.slate}/>
          </g>;
        })}
        {filled
          ? <g transform={`translate(${GAP} ${GROUND}) scale(${0.7 + 0.3 * pop(f, 396)}) translate(${-GAP} ${-GROUND})`}><Person x={GAP} h={250} color={C.amber} head={C.slate} phone={C.teal}/></g>
          : f >= 250 && <Person x={GAP} h={250} dashed/>}
        {f >= 380 && <Pop at={398} x={GAP} y={820}><g transform={`translate(${GAP} 690)`}>
          <rect x={-84} y={-52} width={168} height={92} rx={30} fill={C.slate}/><path d="M-20 38L0 68L20 38Z" fill={C.slate}/>
          <text textAnchor="middle" y={14} fontSize={52} fontWeight={700} fill={C.white}>You</text>
        </g></Pop>}
        <Person x={920} h={210} color={f >= 444 ? C.teal : C.idle} head={f >= 444 ? C.amber : C.idle} phone={f >= 444 ? C.amber : C.slate}/>
        <Tower x={640} h={440} live={ramp(f, 462, 474)} color={f >= 462 ? C.tealDark : C.idle}/>
        {f >= 130 && f < 196 && <SosBadge x={2060} y={850} r={38 + 5 * Math.sin(f / 4)}/>}
        <Hops points={CHAIN} start={196} keep={f < 408}/>
        <Hops points={REST} start={408}/>
        <Ground/>
      </Camera>
    </g>
    {crowd > 0 && <g opacity={crowd}>
      {ROWS.map((r) => {
        const y = GROUND - r * 215;
        return <g key={r}>
          <rect x={0} y={y} width={1080} height={r ? 5 : 9} fill={r ? C.idle : C.slate}/>
          {Array.from({length: 9}, (_, i) => {
            const x = 60 + i * 120, you = r === 1 && i === 4;
            const distance = Math.hypot(i - 4, (r - 1) * 1.6);
            const on = f >= 500 + distance * 9;
            return <g key={i}>
              {you && <circle cx={x} cy={y - 78} r={110 + 6 * Math.sin(f / 6)} fill={C.amber} opacity={0.22}/>}
              <Person x={x} y={y} h={you ? 172 : 145} color={you ? C.amber : on ? C.teal : C.idle} head={you ? C.slate : on ? C.amber : C.idle} phone={on || you ? C.white : undefined}/>
            </g>;
          })}
        </g>;
      })}
    </g>}
  </Film>;
};

export const MARKETING_FILMS: {id: string; component: FC; durationInFrames: number}[] = [
  {id: '01-already-know-you', component: AlreadyKnowYou, durationInFrames: 375 + END_FRAMES},
  {id: '02-want-a-solution', component: WantASolution, durationInFrames: 510 + END_FRAMES},
  {id: '03-heard-it-before', component: HeardItBefore, durationInFrames: 585 + END_FRAMES},
  {id: '04-only-know-the-problem', component: OnlyKnowTheProblem, durationInFrames: 588 + END_FRAMES},
  {id: '05-dont-see-a-problem', component: DontSeeAProblem, durationInFrames: 600 + END_FRAMES},
];
