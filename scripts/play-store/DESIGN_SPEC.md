# Weather Alert — Play Store Design Specification (`v2.19`)

## Brand Identity & Palette
- **App Name:** Weather Alert (`dev.hossain.weatheralert`)
- **Typography:** `Fira Code` (matches `app/src/main/java/dev/hossain/weatheralert/ui/theme/Type.kt`)
- **Icon Palette (`resources/IconKitchen-Output/android/play_store_512.png`):**
  - Cobalt Indigo backdrop: `#3206B9`
  - Sky Cloud Blue: `#4382FF`
  - Ice Cyan badge & wind: `#99EAFF`
  - Deep Navy outline: `#121E3D`

### 5 Cohesive Grounds
| Token | Hex | Role |
|---|---|---|
| `dark` | `#130D3A` | Panoramic Hero (Slides 1–2), Tablet Hero, Feature Graphic, Dark README Banner |
| `light` | `#F4F6FB` | Alert Details slide & Light README Banner |
| `accent_1` | `#CDEEF9` | Ice Cyan Mist (Configure Alerts) |
| `accent_2` | `#CFDDF5` | Sky Slate (User Settings) |
| `accent_3` | `#EED8DC` | Alert Rose Tint (Alert History — echoes active alert cards) |

## Storyboard (Payoff Before Setup)
1. **Phone Slides 1–2 (Panoramic Hero, `1080×1920`):** *Alerts when weather matters.* — Active Snowfall & Rainfall tiles (Toronto, Sapporo, Seattle).
2. **Phone Slide 3 (`1080×1920`):** *24-hour forecast at a glance.* — Alert Details hourly bar chart & reminder notes.
3. **Phone Slide 4 (`1080×1920`):** *Set your snow or rain rule.* — Configure Alerts city search, threshold slider, markdown notes.
4. **Phone Slide 5 (`1080×1920`):** *Pick your weather source.* — 6h/12h/18h check interval + 4 weather API providers.
5. **Phone Slide 6 (`1080×1920`):** *Review past triggered alerts.* — Alert History log with CSV export.
6. **Tablet Gallery (`1920×1200`, 5 slides):** Same 5 core screens in asymmetric 2-column landscape framing (upload to both 7-inch and 10-inch Play Console slots).
7. **Feature Graphic (`1024×500`)** & **README Banners (`1800×600` dark & light)**.
