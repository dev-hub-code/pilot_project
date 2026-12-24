import type { Assignee } from "@/types/user";
/** Mirrors of the backend's order, payment, invoice and portfolio DTOs. */
import type { Money } from "./plan";

export type OrderStatus = "PENDING_PAYMENT" | "CONFIRMED" | "EXPIRED" | "CANCELLED";

/** One plan of an order. */
export interface OrderItem {
  id: string;
  productId: string;
  productCode: string;
  productTitle: string;
  /** What the investor invested (returns are based on it). */
  amount: Money;
  /** The units bought; null on orders placed before units. */
  units: number | null;
  unitPrice: Money | null;
  monthlyRentPercent: number;
  monthlyCapitalReturnPercent: number;
  monthlyPayout: Money;
  tenureMonths: number;
}

export interface Order {
  id: string;
  orderNumber: string;
  userId: string;
  status: OrderStatus;
  total: Money;
  expiresAt: string;
  confirmedAt: string | null;
  closedAt: string | null;
  closeReason: string | null;
  createdAt: string;
  items: OrderItem[];
}

/**
 * Online investors pay through the gateway: its checkout (GATEWAY) or a virtual account for a bank transfer
 * (VIRTUAL_ACCOUNT), confirmed automatically. Network investors pay by bank (BANK_TRANSFER) or cash at the office
 * (OFFICE_CASH), confirmed by finance. Online investors can also pay from their available balance (WALLET), confirmed at
 * once. CARD appears on payments made before card payments were withdrawn.
 */
export type PaymentMethod = "BANK_TRANSFER" | "OFFICE_CASH" | "CARD" | "GATEWAY" | "VIRTUAL_ACCOUNT" | "WALLET";

/**
 * How this investor can pay. `availableBalance` is what an online investor can pay from their balance now;
 * `checkoutLimit` is the most one checkout (GATEWAY) payment can be, a larger order being paid another way.
 */
export interface PaymentMethods {
  methods: PaymentMethod[];
  availableBalance?: Money;
  checkoutLimit?: Money;
}

/** What the gateway's checkout needs, while a gateway payment is pending. */
export interface CheckoutInstructions {
  keyId: string;
  /** The gateway's order for this payment. */
  orderId: string;
  amountPaise: number;
  currency: string;
  merchantName: string;
  description: string;
  prefillName: string | null;
  prefillEmail: string | null;
}

/** Where to pay a pending virtual-account payment: confirmed automatically when the exact amount lands. */
export interface VirtualAccountInstructions {
  amount: Money;
  accountNumber: string;
  ifsc: string;
  accountName: string | null;
  bankName: string | null;
  upiId: string | null;
  payBy: string;
}

/** How to pay an order in cash at the office, while that payment is pending. */
export interface OfficeCashInstructions {
  /** Quoted at the counter. */
  reference: string;
  amount: Money;
  address: string;
  hours: string;
  /** The order lapses if unpaid by then. */
  payBy: string;
  /** The investor's branch, when it takes the cash and gives the receipt itself; null for the office. */
  branch: string | null;
}
export type PaymentStatus = "PENDING" | "SUCCEEDED" | "FAILED" | "CANCELLED" | "REFUND_REQUIRED" | "REFUNDED";

/** An account the company collects investors' money in. */
export interface CompanyBankAccount {
  id: string;
  accountName: string;
  bankName: string;
  branch: string | null;
  accountNumber: string;
  ifscCode: string;
  upiId: string | null;
  active: boolean;
  createdAt: string;
}

export interface BankTransferInstructions {
  /** Quoted on the payment so finance can match it to the order. */
  reference: string;
  amount: Money;
  /** The accounts the investor may pay into. */
  accounts: CompanyBankAccount[];
}

/** CASH_DEPOSIT is no longer accepted; it appears only on earlier payments. */
export type DepositMode = "ONLINE" | "CHEQUE" | "CASH_DEPOSIT";

/** How the investor says they paid a bank payment. */
export interface DepositDetails {
  mode: DepositMode;
  reference: string;
  submittedAt: string;
  companyBankAccountId: string;
  bankName: string | null;
  accountNumber: string | null;
}

export interface Payment {
  id: string;
  orderId: string;
  orderNumber: string | null;
  userId: string;
  method: PaymentMethod;
  provider: string;
  providerReference: string;
  amount: Money;
  status: PaymentStatus;
  failureReason: string | null;
  externalReference: string | null;
  settledAt: string | null;
  refundedAt: string | null;
  refundReference: string | null;
  refundReason: string | null;
  createdAt: string;
  bankTransfer: BankTransferInstructions | null;
  deposit: DepositDetails | null;
  officeCash: OfficeCashInstructions | null;
  /** The receipt number the investor gave for cash paid at the office, once submitted. */
  receiptNumber: string | null;
  receiptSubmittedAt: string | null;
  /** The branch that took the cash, when one did; who took it there is in staff views only. */
  cashBranch: string | null;
  cashReceivedBy: string | null;
  /** When Head Office let the branch hand the cash back. */
  refundAuthorizedAt: string | null;
  checkout: CheckoutInstructions | null;
  virtualAccount: VirtualAccountInstructions | null;
  /** Staff views: the finance member confirming it, who alone may confirm or reject it. */
  assignee?: Assignee | null;
}

export interface InvoiceParty {
  name: string;
  address: string | null;
  taxId: string | null;
  email: string | null;
}

export interface Invoice {
  id: string;
  invoiceNumber: string;
  orderId: string;
  orderNumber: string;
  issuedAt: string;
  issuer: InvoiceParty;
  buyer: InvoiceParty;
  lines: InvoiceLine[];
  total: Money;
  notes: string | null;
}

export interface InvoiceLine {
  lineNumber: number;
  description: string;
  amount: Money;
}

/** AWAITING_ACCEPTANCE: paid; the term and payouts start when the investor accepts the agreement. */
export type HoldingStatus = "AWAITING_ACCEPTANCE" | "ACTIVE" | "MATURED" | "EXITED";

/** One investment under a plan, with its term. */
export interface Holding {
  id: string;
  productId: string;
  productCode: string;
  productTitle: string;
  orderId: string;
  amount: Money;
  monthlyRentPercent: number;
  monthlyCapitalReturnPercent: number;
  monthlyRent: Money;
  monthlyCapitalReturn: Money;
  monthlyPayout: Money;
  tenureMonths: number;
  totalPayout: Money;
  /** ISO dates; the lease ends on leaseEndsOn (exclusive). Null until the investor accepts the lease agreement. */
  leaseStartsOn: string | null;
  leaseEndsOn: string | null;
  status: HoldingStatus;
  confirmedAt: string;
  maturedAt: string | null;
}

export interface Portfolio {
  totalsByCurrency: Money[];
  activeHoldings: number;
  holdings: Holding[];
}
