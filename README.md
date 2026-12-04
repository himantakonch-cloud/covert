# AC Scanner (Android)

Free document scanner from Assam Converter.

- Google's on-phone document scanner (ML Kit): auto capture, edge detection, auto crop, clean-up
- Document mode: any number of pages → one A4 PDF
- ID card mode: front and back on one A4 page at real card size (85.6 × 54 mm)
- PDFs are kept on the phone (and copied to Downloads/AC Scanner)
- Link to a computer: open https://www.assamconverter.com/scan/ and scan the QR (valid 30 s).
  Each scan is locked with AES-256-GCM using a key that exists only in the QR, passed through the
  website and deleted as soon as the browser collects it.

The APK is built by `.github/workflows/build-scanner.yml` on every push to this branch.
