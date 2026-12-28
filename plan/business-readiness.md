# Business readiness: after the demo

Status: **licence files added on 2026-12-27; everything else is planned for after the demo** and must be done before any business use.
Based on a licence scan on 2026-12-27. This is not legal advice; provider terms can change, so recheck them before launch.

## 1. AGAP ownership and licence

The repository is public. `LICENSE` now reserves all rights. It names "The Fellowship (Traveling Salesman) and AGAP contributors" as the copyright holders; the team still needs to confirm that.

- [ ] List everyone who contributed code, design or other assets. Git history shows several contributors.
- [ ] Agree in writing who owns AGAP. Check any school, competition or sponsor rules that affect ownership.
- [ ] Decide whether the repository stays public. Android APK downloads use its GitHub Releases, so going private needs another download location.
- [x] Confirm the terms: all rights reserved, kept for now (decided 2026-12-27).
- [x] Add the root `LICENSE` file and state the terms in `README.md`.
- [x] Add third-party notices for libraries, fonts and map data (`THIRD_PARTY_NOTICES.md`).
- [ ] Make the notices available inside the website and Android app, since users receive those without the repository.

## 2. Must fix before business use

- [x] **Web hosting:** moved from Vercel Hobby (personal or non-commercial use only) to Cloudflare Pages on December 27, 2026.
- [ ] **Map tiles:** replace the public OpenStreetMap tile server with a provider that allows business and offline use, or host our own tiles.
- [ ] **Android tile cache:** replace the 50-year expiry with one the chosen provider allows.
- [ ] **Road data:** stop using public Overpass servers as the app's backend; host our own OpenStreetMap extract.
- [ ] **CDRRMO location:** replace the PhilAtlas-sourced point with one from the city or our own GPS reading.
- [ ] **Fire station location:** replace the point that appears to come from Google Maps in the same way.
- [ ] Check whether those two points are in the live Supabase database. Correct them with a new migration or data update; do not edit migration 028.

## 3. Credits and licence conditions

- [ ] Show the OpenStreetMap credit on the normal Android map.
- [ ] Remove the incorrect CARTO credit from the Android profile screen.
- [ ] Recheck the police, hospital and Red Cross points directly in OpenStreetMap instead of Mapcarta.
- [ ] Review OpenStreetMap share-alike duties for any map database we distribute.
- [ ] Review the `react-leaflet` Hippocratic licence, or switch to plain Leaflet.
- [ ] Confirm whether our team qualifies for Remotion's free licence.
- [ ] Check the terms of the accounts used to make the AI illustrations.

## 4. Unknown sources and privacy

- [ ] Replace the 10 barangay box boundaries with official data and record its source and licence.
- [ ] Find the source of the phone and laptop mockups, `narration.mp3` and `score.mp3`, or remove them.
- [ ] Confirm the origin and licence of `frontend/src/components/Beams/` (used on the landing page), or replace it.
- [x] Check the licence of each direct Android library.
- [ ] Check the Android libraries that those bring in.
- [ ] Get a Philippine Data Privacy Act review covering names, phone numbers, locations and medical emergencies.
- [ ] Before real emergencies: make phones check who sent a reply, and hide SOS locations from the phones and bridges that carry them ([encryption research](../docs/research/mesh-encryption-research.md)).

## Decisions needed

| Decision | Owner | Status |
| --- | --- | --- |
| Who owns AGAP | Team | Open |
| Public or private repository | Team | Open |
| Proprietary or open-source licence | Team | Decided 2026-12-27: all rights reserved for now |
| Web host, tile provider and budget | Team | Open |
