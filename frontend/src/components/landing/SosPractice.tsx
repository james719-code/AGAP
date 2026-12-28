import { useRef, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { CarFront, Flame, HeartPulse, ShieldAlert, TriangleAlert } from 'lucide-react';

const TYPES = [
  { label: 'Medical', icon: HeartPulse },
  { label: 'Fire', icon: Flame },
  { label: 'Accident', icon: CarFront },
  { label: 'Disaster', icon: TriangleAlert },
  { label: 'Crime', icon: ShieldAlert },
];

// Positions are percentages of the dial, clockwise from the top.
const ORBIT = 37;
const ARM_DISTANCE = 17;
const REST = { x: 0, y: 0 };

const angleOf = (index: number) => -Math.PI / 2 + (index * 2 * Math.PI) / TYPES.length;
const pointAt = (index: number, distance: number) => ({
  x: Math.cos(angleOf(index)) * distance,
  y: Math.sin(angleOf(index)) * distance,
});

function nearestType(x: number, y: number) {
  const step = (2 * Math.PI) / TYPES.length;
  const turn = Math.atan2(y, x) + Math.PI / 2;
  return (Math.round(turn / step) + TYPES.length) % TYPES.length;
}

/** A local rehearsal of the Android app's drag-to-send SOS. It makes no network request. */
export function SosPractice() {
  const dialRef = useRef<HTMLDivElement>(null);
  const [offset, setOffset] = useState(REST);
  const [dragging, setDragging] = useState(false);
  const [picked, setPicked] = useState<number | null>(null);
  const [sent, setSent] = useState<string | null>(null);

  const reset = () => {
    setDragging(false);
    setOffset(REST);
    setPicked(null);
  };

  const send = (index: number) => {
    setSent(TYPES[index].label);
    reset();
  };

  const handleMove = (event: PointerEvent<HTMLButtonElement>) => {
    const dial = dialRef.current;
    if (!dragging || !dial) return;
    const box = dial.getBoundingClientRect();
    const x = ((event.clientX - box.left) / box.width) * 100 - 50;
    const y = ((event.clientY - box.top) / box.height) * 100 - 50;
    const distance = Math.hypot(x, y);
    const scale = distance > ORBIT ? ORBIT / distance : 1;
    setOffset({ x: x * scale, y: y * scale });
    setPicked(distance > ARM_DISTANCE ? nearestType(x, y) : null);
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
    if (step) {
      event.preventDefault();
      const next = picked === null ? (step > 0 ? 0 : TYPES.length - 1) : (picked + step + TYPES.length) % TYPES.length;
      setSent(null);
      setPicked(next);
      setOffset(pointAt(next, ARM_DISTANCE + 4));
    } else if ((event.key === 'Enter' || event.key === ' ') && picked !== null) {
      event.preventDefault();
      send(picked);
    } else if (event.key === 'Escape') {
      reset();
    }
  };

  const status = picked !== null
    ? `Release to send ${TYPES[picked].label}`
    : sent
      ? `Practice ${sent} SOS complete. Nothing was sent.`
      : 'Drag SOS toward the help you need';

  return (
    <div className="lp-practice">
      <div ref={dialRef} className="lp-dial" data-dragging={dragging}>
        {TYPES.map(({ label, icon: Icon }, index) => {
          const { x, y } = pointAt(index, ORBIT);
          return (
            <span key={label} className="lp-dial-type" data-picked={picked === index} style={{ left: `${50 + x}%`, top: `${50 + y}%` }}>
              <Icon aria-hidden="true" /> {label}
            </span>
          );
        })}
        <button
          type="button"
          className="lp-puck"
          aria-label="Practice SOS. Choose a type with the arrow keys, then press Enter."
          style={{ left: `${50 + offset.x}%`, top: `${50 + offset.y}%` }}
          onPointerDown={(event) => {
            event.currentTarget.setPointerCapture(event.pointerId);
            setSent(null);
            setDragging(true);
          }}
          onPointerMove={handleMove}
          onPointerUp={() => (dragging && picked !== null ? send(picked) : reset())}
          onPointerCancel={reset}
          onBlur={reset}
          onKeyDown={handleKeyDown}
        >
          SOS
        </button>
      </div>
      <p role="status" className="lp-dial-status" data-sent={sent !== null && picked === null}>{status}</p>
      <p className="lp-dial-note">Practice only. This page can’t send an alert. In an emergency, call <a href="tel:911">911</a>.</p>
    </div>
  );
}
