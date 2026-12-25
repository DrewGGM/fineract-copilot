import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { App, ELEMENTS_SCRIPT } from './app';
import { Portal } from './portal';

const PORTAL: Portal = {
  borrower: { name: 'Test Borrower', accountNo: '000000001', office: 'Head Office', memberSince: '2026-09-25' },
  loans: [
    {
      loanId: 1,
      accountNo: '000000001',
      product: 'Microcredit',
      status: 'Active',
      currency: 'COP',
      principal: 5000000,
      outstanding: 4757066,
      overdue: 0,
      nextInstallment: { dueDate: '2027-01-25', outstanding: 475706 },
    },
  ],
};

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    document.querySelectorAll(`script[src="${ELEMENTS_SCRIPT}"]`).forEach((script) => script.remove());
  });

  it('shows what the borrower owes and their next installment', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/portal').flush(PORTAL);
    http.expectOne('/api/config').flush({ siteKey: null });
    await fixture.whenStable();

    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent).toContain('Test Borrower');
    expect(page.querySelector('.loan dl')?.textContent).toContain('4,757,066');
    expect(page.querySelector('.loan dl')?.textContent).toContain('Jan 25, 2027');
  });

  it('points the chat at the MCP server, without free answers, and asks before an application', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/portal').flush(PORTAL);
    http.expectOne('/api/config').flush({ siteKey: 'tpk_test' });
    await fixture.whenStable();

    const chat = (fixture.nativeElement as HTMLElement).querySelector('aiconnect-chat') as HTMLElement & {
      approval: { rules: { tool: string; effect: string }[] };
    };
    expect(chat.getAttribute('mcp')).toBe('/api/mcp');
    expect(chat.getAttribute('free-answers')).toBe('false');
    expect(chat.approval.rules).toContainEqual({ tool: 'submit_loan_application', effect: 'ask' });
    const script = document.querySelector<HTMLScriptElement>(`script[src="${ELEMENTS_SCRIPT}"]`);
    expect(script?.dataset['siteKey']).toBe('tpk_test');
  });

  it('loads the chat without a site key when none is configured', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/portal').flush(PORTAL);
    http.expectOne('/api/config').flush({ siteKey: null });
    await fixture.whenStable();

    const script = document.querySelector<HTMLScriptElement>(`script[src="${ELEMENTS_SCRIPT}"]`);
    expect(script).not.toBeNull();
    expect(script?.dataset['siteKey']).toBeUndefined();
  });
});
