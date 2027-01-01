import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { ModerationReview } from '../core/models';

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">ADMINISTRATION</div><h1>Review moderation</h1><p>Hide reviews with sensitive or inappropriate comments; hidden reviews no longer affect doctor ratings.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card"><div class="card-header"><div><div class="eyebrow">LATEST REVIEWS</div><h2>Patient feedback</h2></div><span class="count-pill">{{ filteredReviews().length }} of {{ reviews().length }} reviews</span></div>
      <label class="review-filter">Show
        <select name="reviewVisibility" [(ngModel)]="visibilityFilter">
          <option value="VISIBLE">Visible</option>
          <option value="HIDDEN">Hidden</option>
          <option value="ALL">All reviews</option>
        </select>
      </label>
      @if (loading()) { <div class="loading">Loading reviews…</div> }
      @else if (filteredReviews().length === 0) { <div class="empty"><span class="empty-icon">★</span><strong>No reviews in this view</strong><p>New patient feedback will appear here.</p></div> }
      @else { @for (review of filteredReviews(); track review.id) {
        <article class="moderation-review">
          <div class="moderation-review-heading"><div><strong>{{ review.doctorName }}</strong><small>Appointment #{{ review.appointmentId }} · {{ review.createdAt | date:'medium' }}</small></div><span class="badge" [class]="review.hidden ? 'hidden' : 'visible'">{{ review.hidden ? 'Hidden' : 'Visible' }}</span></div>
          <p class="moderation-rating" [attr.aria-label]="review.rating + ' out of 5 stars'">{{ review.rating }} / 5 stars</p>
          <p class="moderation-comment">{{ review.comment || 'No written comment.' }}</p>
          <div class="actions"><button class="button subtle" type="button" (click)="setHidden(review, !review.hidden)" [disabled]="busyReviewId() !== null">{{ review.hidden ? 'Restore review' : 'Hide review' }}</button></div>
        </article>
      } }
    </section>
  `,
})
export class ReviewModerationPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly reviews = signal<ModerationReview[]>([]);
  protected readonly loading = signal(true);
  protected readonly busyReviewId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');
  protected visibilityFilter: 'VISIBLE' | 'HIDDEN' | 'ALL' = 'VISIBLE';

  ngOnInit(): void { void this.load(); }
  protected filteredReviews(): ModerationReview[] {
    if (this.visibilityFilter === 'ALL') return this.reviews();
    return this.reviews().filter(review => review.hidden === (this.visibilityFilter === 'HIDDEN'));
  }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    this.success.set('');
    try { this.reviews.set(await firstValueFrom(this.api.get<ModerationReview[]>('/admin/reviews'))); }
    catch (error: unknown) { this.error.set(errorMessage(error)); }
    finally { this.loading.set(false); }
  }
  protected async setHidden(review: ModerationReview, hidden: boolean): Promise<void> {
    this.busyReviewId.set(review.id);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(
        this.api.patch<ModerationReview>(`/admin/reviews/${review.id}/visibility`, { hidden }),
      );
      this.reviews.update(items => items.map(item => item.id === updated.id ? updated : item));
      this.success.set(hidden ? 'Review hidden from the doctor directory.' : 'Review restored to the doctor directory.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busyReviewId.set(null);
    }
  }
}
