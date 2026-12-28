import { useState } from 'react';
import { Check } from 'lucide-react';
import { requestLink } from './contact';

const PLANS = [
  { id: 'starter', name: 'Barangay / Starter', price: 48_000, fit: 'Small towns, or a few barangays to begin with' },
  { id: 'standard', name: 'Municipal Standard', price: 72_000, fit: 'The town center and its hazard zones', recommended: true },
  { id: 'city', name: 'City / Wide-Area', price: 96_000, fit: 'Large, coastal or upland areas' },
];

const INCLUDED = [
  'Command Center for your disaster office',
  'Responder app for your teams',
  'Free app for every resident',
  '2 to 3 days of on-site training',
  'Printed guides and QR posters',
  'Support all year',
];

// RA 10121, section 21: at least 5% of estimated regular revenue, of which 30% is the Quick Response Fund.
const DISASTER_FUND_RATE = 0.05;
const PREPAREDNESS_RATE = 0.7;
const MAX_REVENUE = 100_000_000_000;

const peso = (amount: number) => `₱${Math.round(amount).toLocaleString('en-PH')}`;

function formatShare(share: number) {
  if (share > 1) return 'more than 100%';
  const percent = share * 100;
  return percent < 0.1 ? 'less than 0.1%' : `${percent.toFixed(percent < 10 ? 1 : 0)}%`;
}

export function PricingPlans() {
  const [selectedId, setSelectedId] = useState('standard');
  const [revenue, setRevenue] = useState(100_000_000);
  const plan = PLANS.find(({ id }) => id === selectedId) ?? PLANS[1];
  const preparedness = revenue * DISASTER_FUND_RATE * PREPAREDNESS_RATE;
  const share = preparedness > 0 ? plan.price / preparedness : null;

  return (
    <>
      <fieldset className="lp-plans">
        <legend className="sr-only">Choose a plan</legend>
        {PLANS.map(({ id, name, price, fit, recommended }) => (
          <label key={id} className="lp-plan">
            <input type="radio" name="plan" value={id} checked={selectedId === id} onChange={() => setSelectedId(id)} />
            <span className="lp-plan-name">{name}{recommended && <em>Recommended</em>}</span>
            <span className="lp-plan-price">{peso(price)} <small>a year</small></span>
            <span className="lp-plan-month">Works out to {peso(price / 12)} a month</span>
            <span className="lp-plan-fit">{fit}</span>
          </label>
        ))}
      </fieldset>

      <div className="lp-plan-detail">
        <div>
          <h3>Every plan includes</h3>
          <ul className="lp-included">
            {INCLUDED.map((item) => <li key={item}><Check aria-hidden="true" />{item}</li>)}
          </ul>
          <p>There is no equipment to buy. AGAP runs on the phones and computers you already have.</p>
        </div>

        <div className="lp-budget">
          <h3>Check it against your disaster fund</h3>
          <label htmlFor="lgu-revenue">Your LGU’s estimated yearly revenue</label>
          <div className="lp-money">
            <span aria-hidden="true">₱</span>
            <input
              id="lgu-revenue"
              inputMode="numeric"
              autoComplete="off"
              value={revenue ? revenue.toLocaleString('en-PH') : ''}
              onChange={(event) => setRevenue(Math.min(Number(event.target.value.replace(/\D/g, '')), MAX_REVENUE))}
            />
          </div>
          <dl>
            <div><dt>Disaster fund, at least 5%</dt><dd>{peso(revenue * DISASTER_FUND_RATE)}</dd></div>
            <div><dt>For preparedness, 70% of that</dt><dd>{peso(preparedness)}</dd></div>
          </dl>
          <div className="lp-share" aria-hidden="true"><i style={{ width: `${Math.min(share ?? 0, 1) * 100}%` }} /></div>
          <p role="status">
            {share === null
              ? 'Enter your revenue to see the share.'
              : <><strong>{plan.name} would use {formatShare(share)}</strong> of the preparedness amount.</>}
          </p>
        </div>
      </div>

      <div className="lp-plan-end">
        <a href={requestLink(`AGAP quotation: ${plan.name}`)} className="lp-btn lp-btn-red">Request a quotation for {plan.name}</a>
        <p>Planned yearly rates. Your quotation confirms taxes and final terms. The fund estimate follows RA 10121; your budget office and BAC decide the fund source and procurement method.</p>
      </div>
    </>
  );
}
