# AGAP marketing videos

Five short vertical videos (1080 × 1920, 30 fps), one per stage of audience awareness. Each opens on what that viewer already cares about, and AGAP is only named once it is relevant.

| File | Who it is for | Opens with | Ends with |
|---|---|---|---|
| `01-already-know-you.mp4` | Knows AGAP, has not installed it | "When storm signals go up, phone signals go down." | Install it before the storm. |
| `02-want-a-solution.mp4` | Looking for a way to call for help offline | "Send an SOS even with no signal." | No signal. Still heard. |
| `03-heard-it-before.mp4` | Skeptical of safety apps | "Every emergency app promises to help." | Help, carried by neighbors. |
| `04-only-know-the-problem.mp4` | Has lost signal in a storm, knows no fix | "11:47 PM. The water is on the second step." | Don't face it unheard. |
| `05-dont-see-a-problem.mp4` | Feels safe, would scroll past an app ad | "You're probably safe tonight." | Be the signal for your barangay. |

## Storyboards

**01 · Already know you.** Storm warnings climb while phone bars fall → an empty slot on a phone, AGAP drops in → a three-step checklist to finish while the sky is clear → install.

**02 · Want a solution.** The real SOS screen with no signal → drag and release → the SOS hops along nearby phones → responders see it → the reply comes back → install.

**03 · Heard it before.** A row of identical apps → the tower falls and they all go dark → neighbors carry a house together → the house becomes an SOS → it hops phone to phone → the Bayanihan Relay is named → install.

**04 · Only know the problem.** Rising water on the stairs → "Not sent" → "No service" → one lit window in a dark neighborhood → the phone next door picks it up → a reply arrives → install.

**05 · Don't see a problem.** A cosy window in the rain → someone a few streets away in trouble → their SOS hops, then stops at a gap → the gap is the viewer → the barangay lights up → install.

## Claims to keep accurate

- Relaying needs AGAP phones within range and a route to responders. Every end card says so.
- AGAP does not replace 911. Every end card says so.
- The scenes are illustrations, not real incidents or testimonials.
- "Bayanihan Relay" is a proposed name. Check that it is available before publishing.

## Editing and rendering

The `.mp4` files and sound effects are too large for git, so they are ignored. On a new clone, run `node remotion/scripts/marketing-sfx.mjs` once before rendering.

Source is in `remotion/src/marketing/`. Preview with `npm --prefix remotion run dev`, and re-render everything into this folder with `npm --prefix remotion run render:marketing`. Add an id such as `-- 03-heard-it-before` to render only one.
