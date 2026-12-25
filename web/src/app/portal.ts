// The shapes of the Spring app's /api/portal and /api/config answers.

export interface Installment {
  dueDate: string;
  outstanding: number;
}

export interface LoanSummary {
  loanId: number;
  accountNo: string;
  product: string;
  status: string;
  currency: string;
  principal: number;
  outstanding: number;
  overdue: number;
  nextInstallment: Installment | null;
}

export interface Portal {
  borrower: { name: string; accountNo: string; office: string; memberSince: string };
  loans: LoanSummary[];
}

export interface PageConfig {
  siteKey: string | null;
}
