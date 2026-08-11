import { Component, EventEmitter, Input, OnChanges, Output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { BoundingBox, InvoiceResponse, InvoiceService } from '../../core/invoice/invoice.service';

@Component({
  selector: 'app-review-detail',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './review-detail.component.html',
  styleUrl: './review-detail.component.css'
})
export class ReviewDetailComponent implements OnChanges {
  @Input({ required: true }) invoice!: InvoiceResponse;
  @Output() decided = new EventEmitter<void>();

  reviewer = '';
  reason = '';
  submitting = signal(false);
  error = signal<string | null>(null);
  imageUrl = signal<string | null>(null);
  selectedIndex = signal<number | null>(null);
  selectedBox = signal<BoundingBox | null>(null);

  constructor(private invoices: InvoiceService) {}

  ngOnChanges(): void {
    this.imageUrl.set(null);
    this.error.set(null);
    this.selectedIndex.set(null);
    this.selectedBox.set(null);
    // Fetched as a Blob (not a plain <img src>) so the auth interceptor's header applies.
    this.invoices.getFile(this.invoice.id).subscribe({
      next: (blob) => this.imageUrl.set(URL.createObjectURL(blob)),
      error: () => this.imageUrl.set(null)
    });
  }

  selectItem(index: number, box: BoundingBox | null): void {
    if (!this.hasBox(box)) {
      return;
    }
    // Clicking the already-selected row toggles the highlight off.
    if (this.selectedIndex() === index) {
      this.selectedIndex.set(null);
      this.selectedBox.set(null);
      return;
    }
    this.selectedIndex.set(index);
    this.selectedBox.set(box);
  }

  hasBox(box: BoundingBox | null | undefined): box is BoundingBox {
    return !!box && box.x != null && box.y != null && box.width != null && box.height != null;
  }

  decide(outcome: 'APPROVED' | 'REJECTED'): void {
    if (!this.reviewer || !this.reason) {
      this.error.set('Reviewer name and reason are required.');
      return;
    }
    this.error.set(null);
    this.submitting.set(true);
    this.invoices.review(this.invoice.id, outcome, this.reviewer, this.reason).subscribe({
      next: () => {
        this.submitting.set(false);
        this.decided.emit();
      },
      error: (err) => {
        this.error.set(err?.error?.message ?? 'Review submission failed.');
        this.submitting.set(false);
      }
    });
  }

  noop(): void {
    // Prevents the form's Enter-key default submit; decisions only fire from the explicit buttons.
  }
}
