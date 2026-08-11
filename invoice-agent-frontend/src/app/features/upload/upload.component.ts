import { Component, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InvoiceResponse, InvoiceService } from '../../core/invoice/invoice.service';

@Component({
  selector: 'app-upload',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './upload.component.html',
  styleUrl: './upload.component.css'
})
export class UploadComponent {
  idempotencyKey = crypto.randomUUID();
  file: File | null = null;
  submitting = signal(false);
  error = signal<string | null>(null);
  result = signal<InvoiceResponse | null>(null);

  constructor(private invoices: InvoiceService) {}

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.file = input.files?.[0] ?? null;
  }

  submit(): void {
    if (!this.file) {
      return;
    }
    this.error.set(null);
    this.result.set(null);
    this.submitting.set(true);
    this.invoices.upload(this.file, this.idempotencyKey).subscribe({
      next: (response) => {
        this.result.set(response);
        this.submitting.set(false);
        this.idempotencyKey = crypto.randomUUID();
      },
      error: (err) => {
        this.error.set(err?.error?.message ?? 'Upload failed.');
        this.submitting.set(false);
      }
    });
  }
}
