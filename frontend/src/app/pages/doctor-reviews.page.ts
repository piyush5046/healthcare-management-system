import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { DoctorReviewForDoctor } from '../core/models';

interface ReviewDraft extends DoctorReviewForDoctor { draftResponse: string }

@Component({
  imports: [CommonModule, FormsModule],
  template: `
    <div class="page-heading"><div><div class="eyebrow">PATIENT FEEDBACK</div><h1>Review responses</h1><p>Respond to feedback from patients you have treated. Responses are public while the review is visible.</p></div><button class="button secondary" type="button" (click)="load()" [disabled]="loading()">Refresh</button></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }}</div> }
    @if (success()) { <div class="notice success" role="status">{{ success() }}</div> }
    <section class="card">
      <div class="card-header"><div><div class="eyebrow">YOUR REVIEWS</div><h2>Patient feedback</h2></div><span class="count-pill">{{ reviews().length }} reviews</span></div>
      @if (loading()) { <div class="loading">Loading reviews…</div> }
      @else if (reviews().length === 0) { <div class="empty"><span class="empty-icon">★</span><strong>No reviews yet</strong><p>Verified reviews for your completed appointments will appear here.</p></div> }
      @else { @for (review of reviews(); track review.id) {
        <article class="doctor-response-review">
          <div class="moderation-review-heading"><div><strong>{{ review.rating }} / 5 stars</strong><small>{{ review.createdAt | date:'medium' }}</small></div><span class="badge" [class]="review.hidden ? 'hidden' : 'visible'">{{ review.hidden ? 'Hidden' : 'Visible' }}</span></div>
          <p class="moderation-comment">{{ review.comment || 'No written comment.' }}</p>
          @if (review.doctorResponse) { <div class="doctor-review-response"><strong>Your public response</strong><p>{{ review.doctorResponse }}</p><small>Updated {{ review.doctorResponseAt | date:'medium' }}</small></div> }
          @if (review.hidden) {
            <p class="form-help">This review is hidden from the public directory, so its response cannot be changed.</p>
            @if (review.doctorResponse) { <button class="button subtle danger-text" type="button" (click)="removeResponse(review)" [disabled]="busyReviewId() !== null">Remove response</button> }
          } @else {
            <form (ngSubmit)="saveResponse(review)" class="form-stack">
              <label [for]="'review-response-' + review.id">{{ review.doctorResponse ? 'Edit response' : 'Write a public response' }}
                <textarea [id]="'review-response-' + review.id" [name]="'response-' + review.id" [value]="review.draftResponse" (input)="updateDraft(review, $event)" maxlength="1000" rows="3" [disabled]="busyReviewId() !== null" placeholder="Keep your response professional and avoid sharing private health information."></textarea>
              </label>
              <div class="actions">
                <button class="button primary" type="submit" [disabled]="busyReviewId() !== null || !review.draftResponse.trim()">{{ busyReviewId() === review.id ? 'Saving…' : review.doctorResponse ? 'Update response' : 'Publish response' }}</button>
                @if (review.doctorResponse) { <button class="button subtle danger-text" type="button" (click)="removeResponse(review)" [disabled]="busyReviewId() !== null">Delete response</button> }
              </div>
            </form>
          }
        </article>
      } }
    </section>
  `,
})
export class DoctorReviewsPage implements OnInit {
  private readonly api = inject(ApiService);
  protected readonly reviews = signal<ReviewDraft[]>([]);
  protected readonly loading = signal(true);
  protected readonly busyReviewId = signal<number | null>(null);
  protected readonly error = signal('');
  protected readonly success = signal('');

  ngOnInit(): void { void this.load(); }

  protected updateDraft(review: ReviewDraft, event: Event): void {
    if (event.target instanceof HTMLTextAreaElement) review.draftResponse = event.target.value;
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    this.success.set('');
    try {
      const reviews = await firstValueFrom(this.api.get<DoctorReviewForDoctor[]>('/doctor/reviews'));
      this.reviews.set(reviews.map(review => ({ ...review, draftResponse: review.doctorResponse ?? '' })));
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected async saveResponse(review: ReviewDraft): Promise<void> {
    this.busyReviewId.set(review.id);
    this.error.set('');
    this.success.set('');
    try {
      const updated = await firstValueFrom(this.api.put<DoctorReviewForDoctor>(
        `/doctor/reviews/${review.id}/response`, { response: review.draftResponse.trim() },
      ));
      this.reviews.update(items => items.map(item => item.id === review.id
        ? { ...updated, draftResponse: updated.doctorResponse ?? '' } : item));
      this.success.set('Your response is now public.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busyReviewId.set(null);
    }
  }

  protected async removeResponse(review: ReviewDraft): Promise<void> {
    this.busyReviewId.set(review.id);
    this.error.set('');
    this.success.set('');
    try {
      await firstValueFrom(this.api.delete<void>(`/doctor/reviews/${review.id}/response`));
      this.reviews.update(items => items.map(item => item.id === review.id
        ? { ...item, doctorResponse: null, doctorResponseAt: null, draftResponse: '' } : item));
      this.success.set('Your response was removed.');
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.busyReviewId.set(null);
    }
  }
}
