import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';

@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-root',
  styleUrl: './app.component.css',
  templateUrl: './app.component.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly logoutError = signal<string | null>(null);
  private readonly router = inject(Router);

  protected async logout(): Promise<void> {
    this.logoutError.set(null);
    try {
      await this.auth.logout();
    } catch {
      this.logoutError.set('Signed out locally, but the server could not confirm sign-out. Please retry.');
    }
    void this.router.navigate(['/login']);
  }
}
