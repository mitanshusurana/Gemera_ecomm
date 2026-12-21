import { Routes } from "@angular/router";
import { authGuard } from "./guards/auth.guard";

export const routes: Routes = [
  {
    path: "",
    loadComponent: () => import("./pages/home").then(m => m.HomeComponent)
  },
  {
    path: "login",
    loadComponent: () => import("./pages/login").then(m => m.LoginComponent)
  },
  {
    path: "forgot-password",
    loadComponent: () => import("./pages/forgot-password").then(m => m.ForgotPasswordComponent)
  },
  {
    path: "reset-password",
    loadComponent: () => import("./pages/reset-password").then(m => m.ResetPasswordComponent)
  },
  {
    path: "products",
    loadComponent: () => import("./pages/products").then(m => m.ProductsComponent)
  },
  {
    path: "products/:id",
    loadComponent: () => import("./pages/product-detail").then(m => m.ProductDetailComponent)
  },
  {
    // Printed label QR codes point here; resolves the SKU and redirects to /products/:id.
    path: "p/:sku",
    loadComponent: () => import("./pages/sku-redirect").then(m => m.SkuRedirectComponent)
  },
  {
    path: "builder",
    loadComponent: () => import("./pages/builder").then(m => m.BuilderComponent)
  },
  {
    path: "compare",
    loadComponent: () => import("./pages/compare").then(m => m.CompareComponent)
  },
  {
    path: "cart",
    loadComponent: () => import("./pages/cart").then(m => m.CartComponent)
  },
  {
    path: "checkout",
    loadComponent: () => import("./pages/checkout").then(m => m.CheckoutComponent)
  },
  {
    path: "track-order",
    loadComponent: () => import("./pages/track-order").then(m => m.TrackOrderComponent),
    canActivate: [authGuard]
  },
  {
    path: "verify-certificate",
    loadComponent: () => import("./pages/verify-certificate").then(m => m.VerifyCertificateComponent),
  },
  {
    path: "gift-card",
    loadComponent: () => import("./pages/gift-card").then(m => m.GiftCardComponent)
  },
  {
    path: "exchange",
    loadComponent: () => import("./pages/exchange").then(m => m.ExchangeComponent)
  },
  {
    path: "wishlist",
    loadComponent: () => import("./pages/wishlist").then(m => m.WishlistComponent)
  },
  {
    path: "account",
    loadComponent: () => import("./pages/account").then(m => m.AccountComponent),
    canActivate: [authGuard]
  },
  {
    path: "order-confirmation",
    loadComponent: () => import("./pages/order-confirmation").then(m => m.OrderConfirmationComponent),
  },
  {
    path: "rfq",
    loadComponent: () => import("./pages/rfq-request").then(m => m.RFQRequestComponent)
  },
  {
    path: "treasure",
    loadComponent: () => import("./pages/treasure-chest").then(m => m.TreasureChestComponent)
  },
  {
    // Daily metal rate board, 30-day history and value calculator.
    path: "gold-rate",
    loadComponent: () => import("./pages/gold-rate").then(m => m.GoldRateComponent)
  },
  {
    path: "stores",
    loadComponent: () => import("./pages/store-locator").then(m => m.StoreLocatorComponent)
  },
  {
    path: "about",
    loadComponent: () => import("./pages/about").then(m => m.AboutComponent)
  },
  {
    path: "contact",
    loadComponent: () => import("./pages/contact").then(m => m.ContactComponent)
  },
  {
    path: "privacy",
    loadComponent: () => import("./pages/privacy").then(m => m.PrivacyPolicyComponent)
  },
  {
    // Returns and exchanges (RMA): raise a request on a delivered order, list mine.
    path: "returns/new/:orderId",
    loadComponent: () => import("./pages/return-new").then(m => m.ReturnNewComponent),
    canActivate: [authGuard]
  },
  {
    path: "returns/mine",
    loadComponent: () => import("./pages/returns-mine").then(m => m.ReturnsMineComponent),
    canActivate: [authGuard]
  },
  {
    // Returns, shipping and cancellation. The storefront promised 30-day
    // returns in six places with no policy page behind any of them.
    path: "returns",
    loadComponent: () => import("./pages/policies").then(m => m.PoliciesComponent)
  },
  {
    // Consultations with a slot grid per store (AppointmentService).
    path: "appointments",
    loadComponent: () => import("./pages/appointments").then(m => m.AppointmentsComponent)
  },
  {
    path: "shipping",
    redirectTo: "returns",
    pathMatch: "full"
  },
  {
    path: "cancellation",
    redirectTo: "returns",
    pathMatch: "full"
  },
  {
    path: "terms",
    loadComponent: () => import("./pages/terms").then(m => m.TermsComponent)
  },
  {
    path: "journal",
    loadComponent: () => import("./pages/journal").then(m => m.JournalComponent)
  },
  {
    // One buying guide; staff write the guides in the Admin and the store API serves them.
    path: "journal/:slug",
    loadComponent: () => import("./pages/journal-article").then(m => m.JournalArticleComponent)
  },
  {
    path: "custom-design",
    loadComponent: () => import("./pages/custom-design").then(m => m.CustomDesignComponent)
  },
  {
    // Repair and service jobs: catalogue + request form, then public tracking by job number + phone.
    path: "repairs",
    loadComponent: () => import("./pages/repairs").then(m => m.RepairsComponent)
  },
  {
    path: "repairs/track",
    loadComponent: () => import("./pages/repair-track").then(m => m.RepairTrackComponent)
  },
  {
    path: "repairs/track/:jobNumber",
    loadComponent: () => import("./pages/repair-track").then(m => m.RepairTrackComponent)
  },
  { path: "**", redirectTo: "" },
];
