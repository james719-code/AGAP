import { useEffect, useRef, useState } from 'react';
import { Menu, X } from 'lucide-react';
import { Link } from 'react-router-dom';
import agapLogo from '@/assets/landing/agap-wordmark.webp';
import { requestLink } from './contact';
import { NAV_ITEMS } from './navigation';

export function LandingHeader({ onDownload }: { onDownload: () => void }) {
  const [menuOpen, setMenuOpen] = useState(false);
  const [activeSection, setActiveSection] = useState('');
  const menuButtonRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!menuOpen) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      event.preventDefault();
      setMenuOpen(false);
      menuButtonRef.current?.focus();
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [menuOpen]);

  useEffect(() => {
    // Every section is observed so the highlight clears in the ones without a link.
    const observer = new IntersectionObserver(
      (entries) => {
        const current = entries.find((entry) => entry.isIntersecting);
        if (current) setActiveSection(current.target.id);
      },
      { rootMargin: '-30% 0px -69% 0px' },
    );
    document.querySelectorAll('#main-content > section').forEach((section) => observer.observe(section));
    return () => observer.disconnect();
  }, []);

  const links = NAV_ITEMS.map(({ id, label }) => (
    <a key={id} href={`#${id}`} aria-current={activeSection === id ? 'location' : undefined} onClick={() => setMenuOpen(false)}>
      {label}
    </a>
  ));

  return (
    <>
      <a href="#main-content" className="lp-skip">Skip to main content</a>
      <p className="lp-hotline"><span>In immediate danger? Call <a href="tel:911">911</a> first.</span> <span>AGAP doesn’t replace emergency hotlines.</span></p>
      <header className="lp-header">
        <div className="lp-wrap">
          <a href="#top" aria-label="AGAP home"><img src={agapLogo} width={451} height={96} alt="AGAP PH" className="lp-logo" /></a>
          <nav aria-label="Primary" className="lp-nav">{links}</nav>
          <div className="lp-header-actions">
            <Link to="/login" className="lp-signin">Sign in</Link>
            <button type="button" onClick={onDownload} className="lp-signin">Get the app</button>
            <a href={requestLink('AGAP demo request')} className="lp-btn lp-btn-ink lp-btn-small">Request a demo</a>
            <button
              ref={menuButtonRef}
              type="button"
              className="lp-menu-button"
              onClick={() => setMenuOpen((open) => !open)}
              aria-expanded={menuOpen}
              aria-controls="mobile-navigation"
              aria-label={menuOpen ? 'Close menu' : 'Open menu'}
            >
              {menuOpen ? <X aria-hidden="true" /> : <Menu aria-hidden="true" />}
            </button>
          </div>
        </div>
        {menuOpen && (
          <nav id="mobile-navigation" aria-label="Mobile" className="lp-mobile-nav">
            {links}
            <button type="button" onClick={() => { setMenuOpen(false); onDownload(); }}>Get the app</button>
            <Link to="/login">Command Center sign in</Link>
          </nav>
        )}
      </header>
    </>
  );
}
