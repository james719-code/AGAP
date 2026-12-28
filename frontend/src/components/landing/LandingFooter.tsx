import { Link } from 'react-router-dom';
import agapLogo from '@/assets/landing/agap-wordmark.webp';
import teamLogo from '@/assets/landing/traveling-salesman.webp';
import { NAV_ITEMS } from './navigation';

export function LandingFooter() {
  return (
    <footer className="lp-footer">
      <div className="lp-wrap">
        <div className="lp-footer-top">
          <div>
            <a href="#top" aria-label="AGAP, back to top"><img src={agapLogo} width={451} height={96} loading="lazy" alt="AGAP PH" className="lp-logo" /></a>
            <p>Accelerated Geolocation-based Assistance and Protection, by AGAP Information Technology Solutions, Goa, Camarines Sur.</p>
          </div>
          <nav aria-label="Footer">
            {NAV_ITEMS.map(({ id, label }) => <a key={id} href={`#${id}`}>{label}</a>)}
            <Link to="/login">Command Center sign in</Link>
          </nav>
          <div className="lp-footer-team">
            <img src={teamLogo} width={144} height={144} loading="lazy" alt="Traveling Salesman team emblem" />
            <p>Started by team Traveling Salesman<br />at the Heroes of Innovation Challenge 2026</p>
          </div>
        </div>
        <div className="lp-footer-end">
          <p>&copy; {new Date().getFullYear()} AGAP</p>
          <p>
            Map boundaries adapted from{' '}
            <a href="https://www.geoboundaries.org/api/current/gbOpen/PHL/ADM2/" target="_blank" rel="noreferrer">geoBoundaries</a>
            {' '}(NAMRIA, PSA, OCHA Philippines),{' '}
            <a href="https://creativecommons.org/licenses/by/3.0/igo/" target="_blank" rel="noreferrer">CC BY 3.0 IGO</a>.
            {' '}Console basemap © OpenStreetMap contributors.
          </p>
        </div>
      </div>
    </footer>
  );
}
