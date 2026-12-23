import { Component, ChangeDetectionStrategy, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { WhatsappEnquiryService } from '../services/whatsapp-enquiry.service';
import { ShopMenuService } from '../services/shop-menu.service';

/**
 * The help bubble. Everything in it leads somewhere real: a message goes to the
 * shop's WhatsApp, the rest are links. It used to act out a chat with scripted
 * replies, and answered a typed question with "I'm a generic bot".
 */
@Component({
  selector: 'app-chat-widget',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="fixed bottom-3 right-3 md:bottom-6 md:right-6 z-50 flex flex-col items-end gap-3 pointer-events-none font-sans">

      <section *ngIf="isOpen()" id="help-panel" aria-label="Help"
               class="bg-white rounded-[18px] w-[calc(100vw-1.5rem)] max-w-80 border border-[#e0e0e0] pointer-events-auto animate-fade-in-up overflow-hidden">
        <div class="bg-[#1d1d1f] px-5 py-4 text-white">
          <h2 class="font-semibold text-sm text-white">Ask us anything</h2>
          <p class="text-xs text-[#a1a1a6] mt-0.5">Your message opens in WhatsApp and a person at the shop answers.</p>
        </div>

        <form class="p-5 space-y-3" (submit)="send($event)">
          <textarea name="question" rows="3" [ngModel]="question()" (ngModelChange)="question.set($event)"
                    aria-label="Your question"
                    placeholder="For example: a video of the 6 ct emerald, or a pukhraj around 5 ratti"
                    class="w-full bg-[#f5f5f7] border border-[#e0e0e0] rounded-[12px] px-4 py-3 text-sm text-[#1d1d1f] focus:outline-none focus:border-[#D4AF37]"></textarea>
          <a [href]="whatsappLink()" target="_blank" rel="noopener noreferrer" (click)="close()"
             class="btn-apple-pill w-full !py-3 text-sm">
            Continue in WhatsApp
          </a>
        </form>

        <div class="px-5 pb-5 flex flex-wrap gap-2">
          <a *ngFor="let link of menu.links() | slice:0:4" routerLink="/products" [queryParams]="{ category: link.slug }" (click)="close()"
             class="px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs text-[#1d1d1f] hover:border-[#D4AF37] transition-colors">{{ link.short }}</a>
          <a routerLink="/custom-design" (click)="close()"
             class="px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs text-[#1d1d1f] hover:border-[#D4AF37] transition-colors">Have a piece made</a>
          <a routerLink="/track-order" (click)="close()"
             class="px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs text-[#1d1d1f] hover:border-[#D4AF37] transition-colors">Track an order</a>
        </div>
      </section>

      <button type="button" (click)="isOpen.set(!isOpen())"
              [attr.aria-label]="isOpen() ? 'Close help' : 'Ask us a question'"
              [attr.aria-expanded]="isOpen()"
              aria-controls="help-panel"
              class="pointer-events-auto w-12 h-12 md:w-14 md:h-14 bg-[#D4AF37] hover:bg-[#B5952F] text-black rounded-full flex items-center justify-center text-xl md:text-2xl transition-colors active-press mb-16 lg:mb-0">
        <span aria-hidden="true">{{ isOpen() ? '×' : '💬' }}</span>
      </button>
    </div>
  `,
})
export class ChatWidgetComponent {
  private wa = inject(WhatsappEnquiryService);
  readonly menu = inject(ShopMenuService);

  readonly isOpen = signal(false);
  readonly question = signal('');

  /** With nothing typed, the opener for the page being viewed (names the stone on a product page). */
  whatsappLink(): string {
    const typed = this.question().trim();
    return typed ? this.wa.questionLink(typed) : this.wa.currentLink();
  }

  /** Enter in the form must not reload the page; the link is the action. */
  send(event: Event): void {
    event.preventDefault();
  }

  close(): void {
    this.isOpen.set(false);
  }
}
