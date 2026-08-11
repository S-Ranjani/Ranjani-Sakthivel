import { HttpClient } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface RuleViolation {
  ruleName: string;
  description: string;
  severity: 'INFO' | 'WARNING' | 'CRITICAL';
}

/** Mirrors com.company.invoiceagent.model.BoundingBox: fractions (0-1) of the page's width/height. */
export interface BoundingBox {
  page: number | null;
  x: number | null;
  y: number | null;
  width: number | null;
  height: number | null;
}

export interface LineItem {
  description: string | null;
  quantity: number | null;
  unitPrice: number | null;
  lineTotal: number | null;
  category: string | null;
  confidence: number | null;
  boundingBox: BoundingBox | null;
}

export interface Invoice {
  vendor: string | null;
  amount: number | null;
  date: string | null;
  invoiceNumber: string | null;
  lineItems: LineItem[] | null;
  category: string | null;
  categoryConfidence: number | null;
  fieldBoundingBoxes: Record<string, BoundingBox> | null;
}

/** Mirrors com.company.invoiceagent.api.InvoiceResponse field-for-field. */
export interface InvoiceResponse {
  id: string;
  state: 'PROCESSING' | 'PENDING_REVIEW' | 'DECIDED' | 'FAILED';
  outcome: 'APPROVED' | 'REJECTED' | 'PENDING_HUMAN_REVIEW' | null;
  invoiceNumber: string | null;
  vendor: string | null;
  amount: number | null;
  invoiceDate: string | null;
  category: string | null;
  invoice: Invoice | null;
  parser: string | null;
  extractionConfidence: number | null;
  missingFields: string[] | null;
  fieldConfidences: Record<string, number> | null;
  categoryConfidence: number | null;
  categoryAnomalous: boolean | null;
  categoryBasis: string | null;
  allowedCategories: string[] | null;
  violations: RuleViolation[] | null;
  humanReview: boolean;
  reviewedBy: string | null;
  reviewReason: string | null;
  summary: string | null;
  processingFailure: string | null;
  deliveryStatus: 'NOT_ATTEMPTED' | 'IN_PROGRESS' | 'SUCCEEDED' | 'FAILED' | null;
  deliveryAttempts: number;
  deliveryError: string | null;
}

@Injectable({ providedIn: 'root' })
export class InvoiceService {
  private readonly base = `${environment.apiUrl}/api/invoices`;

  constructor(private http: HttpClient) {}

  upload(file: File, idempotencyKey: string): Observable<InvoiceResponse> {
    const form = new FormData();
    form.append('file', file);
    form.append('idempotencyKey', idempotencyKey);
    return this.http.post<InvoiceResponse>(`${this.base}/process/multipart`, form);
  }

  getById(id: string): Observable<InvoiceResponse> {
    return this.http.get<InvoiceResponse>(`${this.base}/${id}`);
  }

  getPending(): Observable<InvoiceResponse[]> {
    return this.http.get<InvoiceResponse[]>(`${this.base}/reviews/pending`);
  }

  review(id: string, outcome: 'APPROVED' | 'REJECTED', reviewer: string, reason: string): Observable<InvoiceResponse> {
    return this.http.post<InvoiceResponse>(`${this.base}/${id}/review`, { outcome, reviewer, reason });
  }

  /** responseType 'blob' is required so HttpClient doesn't try to JSON-parse image/PDF bytes. */
  getFile(id: string): Observable<Blob> {
    return this.http.get(`${this.base}/${id}/file`, { responseType: 'blob' });
  }
}
