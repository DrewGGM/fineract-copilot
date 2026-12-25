// Creates the demo data through the Fineract API as Fineract's administrator: the COP currency, the Fineract user
// the portal calls the API as, a microcredit product, the portal's borrower with an active loan two installments
// in, and a second borrower whose loan the portal must never show.
// Each step looks for what it creates first, so a run that stopped halfway finishes on the next start.

const API = process.env.FINERACT_URL;
const HEADERS = {
  authorization: `Basic ${Buffer.from(`${process.env.FINERACT_ADMIN_USERNAME}:${process.env.FINERACT_ADMIN_PASSWORD}`).toString('base64')}`,
  'fineract-platform-tenantid': process.env.FINERACT_TENANT,
  'content-type': 'application/json',
};
const TIME_ZONE = process.env.PORTAL_TIME_ZONE;
const DATES = { dateFormat: 'yyyy-MM-dd', locale: 'en' };
const PORTAL_ROLE = 'Borrower portal';
const PRODUCT = 'MCSB';

async function call(method, path, body) {
  const response = await fetch(`${API}${path}`, { method, headers: HEADERS, body: body && JSON.stringify(body) });
  const text = await response.text();
  if (!response.ok) {
    throw new Error(`${method} ${path} answered ${response.status}: ${text}`);
  }
  return JSON.parse(text);
}

// Today in the tenant's calendar moved by whole months. The day is kept at 28 at most, so every month has it and
// the date of the current month is never after today: Fineract refuses a repayment dated in the future.
function monthsFromToday(months) {
  const [year, month, day] = new Intl.DateTimeFormat('en-CA', { timeZone: TIME_ZONE }).format(new Date()).split('-');
  const date = new Date(Date.UTC(Number(year), Number(month) - 1 + months, Math.min(Number(day), 28)));
  return date.toISOString().slice(0, 10);
}

const isoDate = ([year, month, day]) =>
  `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;

async function addCurrency(code) {
  const { selectedCurrencyOptions } = await call('GET', '/currencies');
  const codes = selectedCurrencyOptions.map((currency) => currency.code);
  if (!codes.includes(code)) {
    await call('PUT', '/currencies', { currencies: [...codes, code] });
  }
}

// The portal's user may only read clients, loans and products and submit applications. Approving, disbursing and
// every other operation stay with the institution's staff.
async function ensurePortalUser() {
  const username = process.env.FINERACT_USERNAME;
  if ((await call('GET', '/users')).some((user) => user.username === username)) {
    return;
  }
  let role = (await call('GET', '/roles')).find((candidate) => candidate.name === PORTAL_ROLE);
  if (!role) {
    const { resourceId } = await call('POST', '/roles', {
      name: PORTAL_ROLE, description: 'Reads borrowers, loans and loan products, and submits loan applications',
    });
    role = { id: resourceId };
  }
  await call('PUT', `/roles/${role.id}/permissions`, {
    permissions: { READ_CLIENT: true, READ_LOAN: true, READ_LOANPRODUCT: true, CREATE_LOAN: true },
  });
  await call('POST', '/users', {
    username, firstname: 'Borrower', lastname: 'Portal', email: 'portal@example.org', officeId: 1, roles: [role.id],
    sendPasswordToEmail: false, passwordNeverExpires: true,
    password: process.env.FINERACT_PASSWORD, repeatPassword: process.env.FINERACT_PASSWORD,
  });
}

async function ensureProduct() {
  const existing = (await call('GET', '/loanproducts')).find((product) => product.shortName === PRODUCT);
  if (existing) {
    return existing.id;
  }
  const { resourceId } = await call('POST', '/loanproducts', {
    name: 'Microcredit for small businesses',
    shortName: PRODUCT,
    description: 'Working capital for small businesses, repaid monthly with equal installments.',
    currencyCode: 'COP',
    digitsAfterDecimal: 0,
    inMultiplesOf: 1,
    principal: 3000000,
    minPrincipal: 500000,
    maxPrincipal: 20000000,
    numberOfRepayments: 12,
    minNumberOfRepayments: 3,
    maxNumberOfRepayments: 36,
    repaymentEvery: 1,
    repaymentFrequencyType: 2,
    interestRatePerPeriod: 2.1,
    interestRateFrequencyType: 2,
    amortizationType: 1,
    interestType: 0,
    interestCalculationPeriodType: 1,
    daysInYearType: 1,
    daysInMonthType: 1,
    transactionProcessingStrategyCode: 'mifos-standard-strategy',
    accountingRule: 1,
    isInterestRecalculationEnabled: false,
    loanScheduleType: 'CUMULATIVE',
    ...DATES,
  });
  return resourceId;
}

async function ensureClient(externalId, firstname, lastname, activationDate) {
  const { pageItems } = await call('GET', `/clients?externalId=${externalId}`);
  if (pageItems.length > 0) {
    return pageItems[0].id;
  }
  const { clientId } = await call('POST', '/clients', {
    officeId: 1, legalFormId: 1, externalId, firstname, lastname, active: true, activationDate, ...DATES,
  });
  return clientId;
}

// A loan disbursed on `disbursedOn` whose first `paidInstallments` installments are paid on their due dates. A loan
// already made by `externalId` is finished from the step it reached.
async function ensureActiveLoan(clientId, productId, externalId, principal, numberOfRepayments, disbursedOn,
  paidInstallments) {
  const { loanAccounts = [] } = await call('GET', `/clients/${clientId}/accounts`);
  let loan = loanAccounts.find((account) => account.externalId === externalId);
  if (!loan) {
    const { loanId } = await call('POST', '/loans', {
      clientId, productId, externalId, principal, numberOfRepayments,
      loanTermFrequency: numberOfRepayments, loanTermFrequencyType: 2, repaymentEvery: 1, repaymentFrequencyType: 2,
      interestRatePerPeriod: 2.1, amortizationType: 1, interestType: 0, interestCalculationPeriodType: 1,
      transactionProcessingStrategyCode: 'mifos-standard-strategy', loanType: 'individual',
      submittedOnDate: disbursedOn, expectedDisbursementDate: disbursedOn, ...DATES,
    });
    loan = { id: loanId };
  }
  let { status, repaymentSchedule } = await call('GET', `/loans/${loan.id}?associations=repaymentSchedule`);
  if (status.pendingApproval) {
    await call('POST', `/loans/${loan.id}?command=approve`, { approvedOnDate: disbursedOn, ...DATES });
    status = { waitingForDisbursal: true };
  }
  if (status.waitingForDisbursal) {
    await call('POST', `/loans/${loan.id}?command=disburse`, { actualDisbursementDate: disbursedOn, ...DATES });
    ({ repaymentSchedule } = await call('GET', `/loans/${loan.id}?associations=repaymentSchedule`));
  }
  const installments = repaymentSchedule.periods.filter((period) => period.period);
  for (const installment of installments.slice(0, paidInstallments).filter((period) => !period.complete)) {
    await call('POST', `/loans/${loan.id}/transactions?command=repayment`, {
      transactionDate: isoDate(installment.dueDate), transactionAmount: installment.totalOutstandingForPeriod,
      paymentTypeId: 1, ...DATES,
    });
  }
  return loan.id;
}

await addCurrency('COP');
await ensurePortalUser();
const productId = await ensureProduct();
const borrower = await ensureClient('portal-borrower-1', 'María Fernanda', 'Ruiz', monthsFromToday(-3));
const loan = await ensureActiveLoan(borrower, productId, 'seed-loan-1', 5000000, 12, monthsFromToday(-2), 2);
const other = await ensureClient('portal-borrower-2', 'Julián', 'Ortega', monthsFromToday(-3));
const otherLoan = await ensureActiveLoan(other, productId, 'seed-loan-2', 2000000, 6, monthsFromToday(-1), 0);
console.log(`Borrower client id ${borrower} with loan ${loan}; other client id ${other} with loan ${otherLoan}.`);
