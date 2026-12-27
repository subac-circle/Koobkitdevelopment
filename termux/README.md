# Build in Termux

1. Install Termux from F-Droid (the Play Store version is outdated).
2. `termux-setup-storage` (allow access), then put the project zip in Downloads.
3. `cd ~ && unzip ~/storage/downloads/koobkitv1.0.1.zip && cd koobkit`
4. `bash termux/setup.sh`   (once, ~10-20 min, ~1-2 GB download)
5. `bash termux/build.sh`   (first build 10-20 min; later builds are faster)

If the build fails, send the "Errors" block it prints (or the end of `build.log`).
Needs ~3 GB free storage and ~4 GB free RAM; close other apps while building.
