import { Injectable, inject } from "@angular/core";
import { HttpClient } from "@angular/common/http";
import { Observable } from "rxjs";
import { ApiConfigService } from "./api-config.service";

@Injectable({
  providedIn: "root",
})
export class EmailNotificationService {
  private apiConfig = inject(ApiConfigService);
  private baseUrl = this.apiConfig.getEndpoint("email");

  constructor(private http: HttpClient) {}

  /**
   * Subscribe user to email notifications
   */
  subscribeToNotifications(email: string): Observable<any> {
    return this.http.post(`${this.baseUrl}/subscribe`, { email });
  }
}
