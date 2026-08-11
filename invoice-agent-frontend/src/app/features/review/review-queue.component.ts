import { Component, OnInit, signal } from '@angular/core';
import { InvoiceResponse, InvoiceService } from '../../core/invoice/invoice.service';
import { ReviewDetailComponent } from './review-detail.component';

@Component({
  selector: 'app-review-queue',
  standalone: true,
  imports: [ReviewDetailComponent],
  templateUrl: './review-queue.component.html',
  styleUrl: './review-queue.component.css'
})
export class ReviewQueueComponent implements OnInit {
  pending = signal<InvoiceResponse[]>([]);
  selected = signal<InvoiceResponse | null>(null);

  constructor(private invoices: InvoiceService) {}

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.invoices.getPending().subscribe((items) => this.pending.set(items));
  }

  select(item: InvoiceResponse): void {
    this.selected.set(item);
  }

  onDecided(): void {
    this.selected.set(null);
    this.load();
  }
}
