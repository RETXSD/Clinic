# UI guide

This guide describes the shared application shell and component classes in `static/css/clinic.css`. Breakpoints are `sm` 640px, `md` 900px, `lg` 1100px, and `xl` 1280px. CSS media queries use those values directly because custom properties cannot be used in media conditions.

## Tokens

| Token group | Values |
| --- | --- |
| Spacing | `--space-1` 4px, `--space-2` 8px, `--space-3` 12px, `--space-4` 16px, `--space-5` 20px, `--space-6` 24px, `--space-7` 32px, `--space-8` 48px, `--space-9` 64px |
| Type | 12, 13, 14, 16, 18, 20, 24, 30px; body uses 14–15px; headings use weight 700 |
| Line height | 1.35 compact, 1.45 small, 1.6 body, 1.2 headings |
| Radius | 6, 8, 12, 16px; pill is 999px and reserved for buttons and badges |
| Shadows | `--shadow-xs`, `--shadow-sm`, `--shadow-md`, `--shadow-lg`; each uses soft layered shadows |
| Z-index | base 0, sticky 20, menu 30, overlay 40, dialog 50, toast 60 |
| Motion | fast 120ms, base 200ms, slow 320ms; `--ease-out: cubic-bezier(.2,.8,.2,1)` and `--ease-in-out: cubic-bezier(.4,0,.2,1)` |
| Palette | brand fill `#e0004d`, brand text `#b8003f`, page background `#f5f6f8`, surface `#ffffff`, border `#e6e8ec`, muted `#5b6472`, placeholder `#6b7280` |
| Status | success `#047857` / `#ecfdf5`, warning `#b45309` / `#fffbeb`, danger `#b91c1c` / `#fef2f2`, info `#1d4ed8` / `#eff6ff` |

Contrast ratios below are calculated using the WCAG relative-luminance formula. Placeholder text is used on white input surfaces.

| Foreground / background | Contrast |
| --- | ---: |
| White / brand fill `#e0004d` | 4.91:1 |
| Brand fill `#e0004d` / page background `#f5f6f8` | 4.54:1 |
| Brand text `#b8003f` / white | 6.75:1 |
| Brand text `#b8003f` / tint `#fff1f5` | 6.16:1 |
| Primary text `#202735` / white | 14.97:1 |
| Body text `#273141` / page background | 12.12:1 |
| Muted text `#5b6472` / white | 5.98:1 |
| Muted text `#5b6472` / page background | 5.53:1 |
| Placeholder `#6b7280` / white | 4.83:1 |
| Success `#047857` / success tint | 5.21:1 |
| Warning `#b45309` / warning tint | 4.84:1 |
| Danger `#b91c1c` / danger tint | 5.91:1 |
| Info `#1d4ed8` / info tint | 6.16:1 |
| White / success, warning, danger, info fills | 5.48:1, 5.02:1, 6.47:1, 6.70:1 |

Spacing guidance: cards use 20–24px padding, fields are separated by 16px, sections by 24px, and table cells use 12px vertical and 16px horizontal padding. Prefer `.stack`, `.cluster`, and `.grid` over one-off layout rules. Use `font-variant-numeric: tabular-nums` for aligned quantities and prices.

## Components

### Card and stat tile

```html
<section class="card">
  <header class="card-header"><h2 class="card-title">Today</h2><a href="/appointments">View all</a></header>
  <div class="card-body">...</div>
</section>
<div class="stat-tile"><span class="text-muted">Appointments</span><strong class="stat-value">24</strong></div>
```

### Buttons

```html
<button class="btn btn-primary btn-md" type="submit">Save</button>
<a class="btn btn-secondary btn-sm" href="/appointments">Cancel</a>
<button class="btn btn-ghost btn-md" type="button">More</button>
<button class="btn btn-danger" type="button">Delete</button>
<button class="btn btn-primary btn-icon-only" type="button" aria-label="Search"><i class="fas fa-magnifying-glass" aria-hidden="true"></i></button>
<button class="btn btn-primary" disabled>Unavailable</button>
<button class="btn btn-primary is-loading" aria-busy="true">Saving</button>
```

Use `btn-sm` or `btn-md` for button sizing; both keep a 44px minimum target. Icon-only buttons need an accessible name. POST forms get a submit lock from `app.js`; loading state text must still describe the action.

### Form field

```html
<div class="field">
  <label for="email">Email</label>
  <input class="input" id="email" type="email" aria-describedby="email-hint email-error"/>
  <span class="field-hint" id="email-hint">Use your clinic account email.</span>
  <span class="field-error" id="email-error" role="alert">Enter a valid email.</span>
</div>
```

Use `.input`, `.select`, or `.textarea` for controls.

### Tables

```html
<div class="table-wrap">
  <table class="table">
    <thead><tr><th>Patient</th><th class="numeric">Amount</th></tr></thead>
    <tbody><tr><td>Ari</td><td class="numeric">Rp 120,000</td></tr></tbody>
  </table>
</div>
```

For a narrow-screen card presentation, add `table--cards` and a `data-label` to each cell:

```html
<table class="table table--cards"><tbody><tr><td data-label="Patient">Ari</td><td data-label="Amount">Rp 120,000</td></tr></tbody></table>
```

### Status badges

```html
<span class="badge badge-confirmed">CONFIRMED</span>
<span class="badge badge-pending">PENDING</span>
<span class="badge badge-approved_awaiting_payment">APPROVED_AWAITING_PAYMENT</span>
<span class="badge badge-pending_reschedule">PENDING_RESCHEDULE</span>
<span class="badge badge-done">DONE</span>
<span class="badge badge-cancelled">CANCELLED</span>
<span class="badge badge-unpaid">UNPAID</span>
<span class="badge badge-paid">PAID</span>
<span class="badge badge-none">NONE</span>
<span class="badge badge-requested">REQUESTED</span>
<span class="badge badge-refunded">REFUNDED</span>
<span class="badge badge-waiting">WAITING</span>
<span class="badge badge-called">CALLED</span>
```

Status text (or an icon with an accessible label) must remain visible: color is never the only status signal. `DONE` is shared by appointments and queue entries.

### Alerts and empty states

```html
<div class="alert alert-success" role="status"><i class="fas fa-circle-check" aria-hidden="true"></i> Changes saved.</div>
<div class="alert alert-danger" role="alert"><i class="fas fa-circle-exclamation" aria-hidden="true"></i> Review the highlighted fields.</div>
<div class="empty-state">
  <div class="empty-state-symbol"><i class="fas fa-inbox" aria-hidden="true"></i></div>
  <h3>No records yet</h3><p>New records will appear here.</p>
  <a class="btn btn-primary btn-sm" href="/appointments">Book an appointment</a>
</div>
```

### Layout utilities

```html
<div class="stack">...</div>
<div class="cluster"><span>Filters</span><button class="btn btn-secondary btn-sm">Apply</button></div>
<div class="grid grid-cols-3"><section class="card">...</section><section class="card">...</section><section class="card">...</section></div>
<span class="text-muted">Secondary text</span><span class="visually-hidden">Screen-reader-only label</span>
```

`grid-cols-2`, `grid-cols-3`, and `grid-cols-4` collapse on small screens. Tables scroll horizontally by default; use the `table--cards` variant only when each cell has a useful `data-label`.

## Legacy classes

The task 31–32 templates no longer use the old layout, form, table, or `legacy-inline-*` classes. Keep new screens on the documented component classes and remove obsolete rules when no template or script references them.

## Motion and accessibility

- Hover feedback uses 120ms; menus use a 160ms opacity/transform transition; page entrance uses 200ms; no animation exceeds 320ms.
- Motion changes opacity and transform. It does not animate width, height, top, or left.
- Reduced-motion preferences disable animation and transitions and restore non-smooth scrolling.
- The authenticated shell starts with a “Skip to content” link and a `<main id="main">` landmark. Keep visible focus rings, meaningful button names, associated field labels, and `role="status"` or `role="alert"` on messages.
- Confirmation forms use `data-confirm`; the shared dialog supports Escape, focus return, and a Cancel action. Keep CSRF inputs and existing form targets.
- Assistant content uses `textContent`; never render model replies as HTML.

## Accessibility

- Every document declares `lang="en"`, has one page-level `h1`, and keeps section headings in order without skipping a level. Decorative icons use `aria-hidden="true"`; interactive controls have visible text or an accessible name.
- Keyboard order follows the page from the skip link through navigation and into the main content. The mobile navigation moves focus to its first link when opened and removes its closed links from the tab order. `:focus-visible` provides a visible ring on keyboard-focused controls.
- The shared confirmation dialog keeps focus inside while open, closes with Escape, and returns focus to the initiating control. The custom modal uses the same keyboard trap and focus return behavior.
- Alerts expose `role="alert"` or `role="status"` with an assertive or polite live region. The assistant conversation uses `role="log"` and a polite live region. Form inputs have associated labels or accessible names.
- Status and availability remain understandable without color: badges include their status text, full slots say “Full” and disable their radio control, and unavailable actions are disabled or accompanied by text.
- Primary touch controls and the mobile navigation links use 44px minimum targets. Long names and email addresses wrap in content or truncate with a title in the account navigation.
- During visual review, use the page matrix in `docs/UI_REVIEW_CHECKLIST.md` at 390, 768, 1024, and 1440px. Check keyboard-only navigation, focus visibility, dialog Escape/focus return, text zoom, and that tables scroll within their own containers without horizontal page scrolling.

## Adding a page

Include the shared head and navigation fragments, use a unique active-page key, and keep the page title in an `<h1>` inside `<main>`:

```html
<th:block th:replace="~{layout/base :: headLinks}"></th:block>
<link rel="stylesheet" th:href="@{/css/clinic.css}"/>
<div class="app-shell">
  <th:block th:replace="~{layout/base :: nav(${user}, 'appointments', ${unreadCount})}"></th:block>
  <main id="main" class="page"><div class="page-content">
    <header class="page-header"><div><h1>Appointments</h1><p>Manage clinic visits.</p></div></header>
  </div></main>
</div>
<th:block th:insert="~{layout/base :: scripts}"></th:block>
```

Current `activePage` keys: all roles use `dashboard`; admin uses `users`, `doctors`, `medicines`, `services`; receptionist uses `appointments`, `queue`, `prescriptions`, `transactions`; doctor uses `appointments`, `records`; patient uses `book`, `appointments`, `records`, `prescriptions`, `assistant`, `transactions`, and `notifications`. Keep role authorization on the navigation links aligned with the existing URL permissions.
