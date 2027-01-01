import { CommonModule } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom, forkJoin } from 'rxjs';
import { ApiService, errorMessage } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Appointment, Doctor, Notification } from '../core/models';

@Component({
  imports: [CommonModule, RouterLink],
  template: `
    <div class="page-heading"><div><div class="eyebrow">YOUR WORKSPACE</div><h1>Good to see you.</h1><p>Here’s what’s happening in your care workspace.</p></div><a class="button secondary" routerLink="/appointments">View appointments <span>→</span></a></div>
    @if (error()) { <div class="notice error" role="alert">{{ error() }} <button class="link-button" (click)="load()">Try again</button></div> }
    @if (loading()) { <div class="loading">Loading your overview…</div> } @else {
      <div class="stat-grid">
        <article class="stat-card"><div class="stat-top"><span>APPOINTMENTS</span><span class="stat-icon mint">▦</span></div><strong>{{ appointments().length }}</strong><small>In your workspace</small></article>
        <article class="stat-card"><div class="stat-top"><span>DOCTORS</span><span class="stat-icon blue">✚</span></div><strong>{{ doctors().length }}</strong><small>Available in the directory</small></article>
        <article class="stat-card"><div class="stat-top"><span>NOTIFICATIONS</span><span class="stat-icon peach">◇</span></div><strong>{{ unread() }}</strong><small>Unread updates</small></article>
      </div>
      <div class="overview-grid"><section class="card"><div class="card-header"><div><div class="eyebrow">AT A GLANCE</div><h2>Recent appointments</h2></div><a class="text-link" routerLink="/appointments">View all →</a></div>
        @if (appointments().length === 0) { <div class="empty"><span class="empty-icon">▦</span><strong>No appointments yet</strong><p>Your appointments will appear here once they’re scheduled.</p>@if (auth.account()?.role === 'PATIENT') { <a class="text-link" routerLink="/doctors">Explore doctors →</a> }</div> }
        @for (appointment of appointments().slice(0, 5); track appointment.id) { <div class="list-row"><div class="list-avatar">✚</div><div class="row-main"><strong>Appointment #{{ appointment.id }}</strong><small>Doctor #{{ appointment.doctorId }} · {{ appointment.startsAt | date:'medium' }}</small></div><span class="badge" [class]="appointment.status.toLowerCase()">{{ appointment.status }}</span></div> }
      </section>
      <section class="card guide-card"><div class="eyebrow">GETTING STARTED</div><h2>Everything in one place.</h2><p>Choose an area to explore the demo and see how your workspace comes together.</p><div class="guide-links"><a routerLink="/doctors"><span>01</span><div><strong>Meet the doctors</strong><small>Browse the directory</small></div><b>→</b></a><a routerLink="/appointments"><span>02</span><div><strong>Manage appointments</strong><small>Keep track of your visits</small></div><b>→</b></a><a routerLink="/notifications"><span>03</span><div><strong>Stay up to date</strong><small>Check your notifications</small></div><b>→</b></a></div></section></div>
    }
  `,
})
export class OverviewPage implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly api = inject(ApiService);
  protected readonly appointments = signal<Appointment[]>([]);
  protected readonly doctors = signal<Doctor[]>([]);
  protected readonly unread = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal('');

  ngOnInit(): void { void this.load(); }
  protected async load(): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      const data = await firstValueFrom(forkJoin({
        appointments: this.api.get<Appointment[]>('/appointments'),
        doctors: this.api.get<Doctor[]>('/doctors'),
        notifications: this.api.get<Notification[]>('/notifications'),
      }));
      this.appointments.set(data.appointments.sort((a, b) => b.startsAt.localeCompare(a.startsAt)));
      this.doctors.set(data.doctors);
      this.unread.set(data.notifications.filter(n => !n.readAt).length);
    } catch (error: unknown) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
}
