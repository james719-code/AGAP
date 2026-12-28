import { lazy, useEffect, useState } from 'react';
import { Plus } from 'lucide-react';
import { Link } from 'react-router-dom';
import citizenApp from '@/assets/landing/app-citizen.webp';
import mapLarge from '@/assets/landing/command-map-1860.webp';
import mapSmall from '@/assets/landing/command-map-1000.webp';
import featureDispatch from '@/assets/landing/feature-dispatch.webp';
import featureResident from '@/assets/landing/feature-resident.webp';
import featureResponder from '@/assets/landing/feature-responder.webp';
import { AlertRouteDemo } from './AlertRouteDemo';
import { CONTACT_EMAIL, requestLink } from './contact';
import { DownloadDialog } from './DownloadDialog';
import { LandingFooter } from './LandingFooter';
import { LandingHeader } from './LandingHeader';
import { PricingPlans } from './PricingPlans';
import { SosPractice } from './SosPractice';
import './landing.css';

// Keep lazy import for chunk split contract in bundleLoading.test.mjs
const Beams = lazy(() => import('@/components/Beams/Beams'));
void Beams;

const FEATURES = [
  {
    image: featureDispatch,
    alt: 'An incident on the map with its location, the nearest eligible unit and a dispatch button.',
    title: 'Your disaster office',
    detail: 'See each alert on one map, find the nearest unit and send it. Every incident is saved, ready to export for your reports.',
  },
  {
    image: featureResponder,
    alt: 'The responder app listing a medical and a fire incident with their status.',
    title: 'Your responders',
    detail: 'Teams get their assignments, a field map and chat on their own Android phones, and update the status as they go.',
  },
  {
    image: featureResident,
    alt: 'The resident app with the SOS button and five kinds of emergency around it.',
    title: 'Your residents',
    detail: 'They send an SOS with their location for free, even with no load. They can see when help is on the way.',
  },
];

const STEPS = [
  { title: 'See a demo', detail: 'We show the app and Command Center to your disaster office, and answer questions.' },
  { title: 'Sign the agreement', detail: 'A memorandum and a data-sharing agreement set out who does what and who can see what.' },
  { title: 'Train your team', detail: 'We spend 2 to 3 days on site with your staff, using your own phones and computers.' },
  { title: 'Run a blackout drill', detail: 'Together we test a no-signal emergency in your barangays before you rely on it.' },
];

const QUESTIONS = [
  { question: 'Does AGAP replace 911 or our hotline?', answer: 'No. Keep your hotlines. AGAP adds another way to reach you when a call or text can’t go through.' },
  { question: 'What if no one nearby has the app?', answer: 'With mobile data or Wi-Fi, the alert goes straight to your Command Center. With no signal, it needs other AGAP phones within Bluetooth range and a path to someone online, so delivery can’t be guaranteed. The more residents who install it, the better the coverage.' },
  { question: 'Do we need to buy radios or servers?', answer: 'No. Your office uses a web browser. Responders and residents use Android phones running Android 7 or later, with Bluetooth. There is no iPhone app yet.' },
  { question: 'Can neighbors see who sent an alert?', answer: 'An alert passed between phones carries no name, phone number or medical details. It does carry a location and is not encrypted over Bluetooth. Full records are only for your authorized staff.' },
  { question: 'How do you stop prank alerts?', answer: 'Your administrators approve accounts before people can sign in, and staff can mark an incident as a false alarm.' },
  { question: 'Is another town already using it?', answer: 'Not yet. AGAP is a working prototype, and we are looking for our first pilot towns in Partido, Camarines Sur. Early partners will shape what we build next.' },
];

function usePrefersReducedMotion() {
  const [reduced, setReduced] = useState(() => window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  useEffect(() => {
    const query = window.matchMedia('(prefers-reduced-motion: reduce)');
    const update = () => setReduced(query.matches);
    query.addEventListener('change', update);
    return () => query.removeEventListener('change', update);
  }, []);
  return reduced;
}

export function LandingPage() {
  const [downloadOpen, setDownloadOpen] = useState(false);
  const reducedMotion = usePrefersReducedMotion();
  const openDownload = () => setDownloadOpen(true);

  return (
    <div className="lp">
      <LandingHeader onDownload={openDownload} />

      <main id="main-content">
        <section id="top" aria-labelledby="hero-title" className="lp-hero">
          <div className="lp-wrap">
            <div className="lp-hero-copy">
              <h1 id="hero-title">When the signal goes down, your town can still call for help</h1>
              <div>
                <p>AGAP gives municipalities and barangays an emergency app for residents and a command center for responders. Alerts can travel phone to phone when there is no network.</p>
                <div className="lp-actions">
                  <a href={requestLink('AGAP demo request')} className="lp-btn lp-btn-red">Request a demo</a>
                  <a href="#pricing" className="lp-btn lp-btn-clear">See plans from ₱48,000 a year</a>
                </div>
              </div>
            </div>
            <figure className="lp-product">
              <img
                className="lp-product-map"
                src={mapLarge}
                srcSet={`${mapSmall} 1000w, ${mapLarge} 1860w`}
                sizes="(max-width: 40rem) 170vw, min(1240px, 95vw)"
                width={1860}
                height={1092}
                fetchPriority="high"
                alt="AGAP Command Center: a map of Legazpi City with incidents and responder units, and a medical alert ready to dispatch to the nearest unit."
              />
              <img className="lp-product-phone" src={citizenApp} width={520} height={1014} alt="AGAP resident app with a large SOS button." />
              <figcaption>Real screens with demo data. Map © OpenStreetMap contributors.</figcaption>
            </figure>
          </div>
        </section>

        <section id="features" aria-labelledby="features-title" className="lp-section">
          <div className="lp-wrap">
            <h2 id="features-title">One system for everyone who responds</h2>
            <ul className="lp-features">
              {FEATURES.map(({ image, alt, title, detail }) => (
                <li key={title}>
                  <img src={image} width={900} height={692} loading="lazy" decoding="async" alt={alt} />
                  <h3>{title}</h3>
                  <p>{detail}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        <section id="offline" aria-labelledby="offline-title" className="lp-teal">
          <AlertRouteDemo animate={!reducedMotion}>
            <h2 id="offline-title">No signal? Phones pass the alert along</h2>
          </AlertRouteDemo>
        </section>

        <section id="pricing" aria-labelledby="pricing-title" className="lp-section lp-paper">
          <div className="lp-wrap">
            <div className="lp-heading-row">
              <h2 id="pricing-title">One yearly price for your whole team</h2>
              <p>Residents never pay. Your LGU pays a yearly subscription, and first-year training and setup are already in the price.</p>
            </div>
            <PricingPlans />
          </div>
        </section>

        <section id="start" aria-labelledby="start-title" className="lp-section">
          <div className="lp-wrap">
            <h2 id="start-title">From first demo to first drill</h2>
            <ol className="lp-steps">
              {STEPS.map(({ title, detail }) => <li key={title}><h3>{title}</h3><p>{detail}</p></li>)}
            </ol>
          </div>
        </section>

        <section id="practice" aria-labelledby="practice-title" className="lp-section lp-paper">
          <div className="lp-wrap lp-split">
            <div className="lp-copy">
              <h2 id="practice-title">Simple enough for any resident</h2>
              <p>One drag sends an SOS. Pull the red button toward the help you need and let go. A stray tap in a pocket won’t send it.</p>
              <p>Try it here, then try it in the app.</p>
              <button type="button" onClick={openDownload} className="lp-btn lp-btn-ink">Get the Android app</button>
            </div>
            <SosPractice />
          </div>
        </section>

        <section id="questions" aria-labelledby="questions-title" className="lp-section">
          <div className="lp-wrap lp-faq">
            <h2 id="questions-title">Common questions</h2>
            <div>
              {QUESTIONS.map(({ question, answer }) => (
                <details key={question}>
                  <summary>{question}<Plus aria-hidden="true" /></summary>
                  <p>{answer}</p>
                </details>
              ))}
            </div>
          </div>
        </section>

        <section id="contact" aria-labelledby="contact-title" className="lp-contact">
          <div className="lp-wrap">
            <div>
              <h2 id="contact-title">Prepare your town before the next storm</h2>
              <p>We’re choosing our first pilot towns in Partido, Camarines Sur. Municipalities and barangays elsewhere are welcome to ask for a demo.</p>
            </div>
            <div>
              <a href={requestLink('AGAP demo request')} className="lp-btn lp-btn-clear">Request a demo</a>
              <p>Or write to <a href={`mailto:${CONTACT_EMAIL}`}>{CONTACT_EMAIL}</a></p>
              <p>Already set up? <Link to="/login">Sign in to the Command Center</Link></p>
            </div>
          </div>
        </section>
      </main>

      <LandingFooter />
      <DownloadDialog open={downloadOpen} onOpenChange={setDownloadOpen} />
    </div>
  );
}
