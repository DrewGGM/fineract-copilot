import { CurrencyPipe, DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, CUSTOM_ELEMENTS_SCHEMA, DOCUMENT, inject, signal } from '@angular/core';
import { PageConfig, Portal } from './portal';

// Pinned with its hash, since the page shows a customer's data and relies on the script's approval gate. A new
// release is taken on purpose, with its new hash.
export const ELEMENTS_SCRIPT =
  'https://cdn.jsdelivr.net/npm/@tensorpass/aiconnect-elements@0.1.27/dist/aiconnect-elements.js';
const ELEMENTS_INTEGRITY = 'sha384-ASbA9YxxvJ/59Sh8AtArA5IbQ+ZKFZKl+XnOnE8E76FpFCP40eFOnb9k3JoZtJhx';

@Component({
  selector: 'app-root',
  imports: [CurrencyPipe, DatePipe],
  schemas: [CUSTOM_ELEMENTS_SCHEMA],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly http = inject(HttpClient);
  private readonly document = inject(DOCUMENT);

  protected readonly portal = signal<Portal | null>(null);
  protected readonly failed = signal(false);

  // submit_loan_application creates a loan in Fineract, so each call waits for the borrower's Approve. The other
  // tools are marked readOnlyHint by the server and run without a card unless the model says a call changes data.
  protected readonly approval = { mode: 'ask', rules: [{ tool: 'submit_loan_application', effect: 'ask' }] };

  protected readonly suggestions = JSON.stringify([
    'How much do I owe?',
    'When is my next installment?',
    'Simulate a 5,000,000 COP loan over 24 months',
  ]);

  protected readonly toolLabels = JSON.stringify({
    get_my_profile: 'Reading your profile',
    list_my_loans: 'Reading your loans',
    get_loan_schedule: 'Reading the repayment schedule',
    list_loan_products: 'Reading the loan products',
    simulate_loan: 'Simulating the loan',
    submit_loan_application: 'Submitting the application',
  });

  constructor() {
    this.http.get<Portal>('/api/portal').subscribe({
      next: (portal) => this.portal.set(portal),
      error: () => this.failed.set(true),
    });
    this.http.get<PageConfig>('/api/config').subscribe({
      next: ({ siteKey }) => this.loadChat(siteKey),
      error: () => this.loadChat(null),
    });
  }

  // The first chat element creates the page's AI Connect client and reads the site key from a script tag's
  // data-site-key at that moment, so the elements script is added once the key is known. Without a key the chat
  // still answers through AI Wallet.
  private loadChat(siteKey: string | null): void {
    const script = this.document.createElement('script');
    script.src = ELEMENTS_SCRIPT;
    script.integrity = ELEMENTS_INTEGRITY;
    script.crossOrigin = 'anonymous';
    if (siteKey) {
      script.dataset['siteKey'] = siteKey;
    }
    this.document.head.append(script);
  }
}
