# OneTerminal

Provincial bus seat booking with QR boarding: an Android app (Kotlin) by **Group 8 – DDR4-6600 CL30**

## What it does
- Pick a terminal, a date and a trip, then choose your seats
- Student, senior and PWD discount (20% off)
- Pay with QR Ph or card (demo only, no real payment)
- Get an e-ticket with a QR code for boarding
- Track your bus on a map

## Running it
Open the folder in Android Studio, wait for Gradle to sync, then press Run.

The tracking map uses openrouteservice. Make a file called `secrets.properties` in the project folder with:

    ORS_API_KEY=your_key_here

Get a free key at https://openrouteservice.org. Without it the app still runs, and the route falls back to straight lines.
