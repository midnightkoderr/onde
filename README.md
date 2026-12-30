# Onde

An offline Wi-Fi signal heatmap mapper for Android. Load or sketch a floor plan, walk around, tap where you are and see where the signal is strong or weak.

**Status:** in development.

## Privacy

Onde has no `INTERNET` permission, so it cannot send anything off your device. It has no analytics and no Google Play Services.

## Permissions

| Permission | Why |
|---|---|
| Wi-Fi state (read and change) | Read the connection and start scans |
| Network state | Get updates about the active Wi-Fi connection |
| Location, nearby Wi-Fi devices | Android requires these for network names and scan results |
| Physical activity | Optional step-assisted guidance |

## Building

Builds run on GitHub Actions. See `.github/workflows/`.

## License

[GPL-3.0](LICENSE)

*Disclaimer: AI-assisted tools were used during the development and documentation of this project.*
