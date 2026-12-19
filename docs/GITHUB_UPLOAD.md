# Publish MARKET AI to the existing GitHub repository

Target repository: `mfxvvhdfvf-cloud/market-ai`  
Target branch: `market-ai-release`

The ChatGPT GitHub connection available for this task is read-only and previously returned HTTP 403 for write operations. Do not retry writes through that connection and do not create another repository.

## One-time publish from your computer

1. Download and extract the final source ZIP.
2. Install Git and GitHub CLI (`gh`) if they are not already installed.
3. From the extracted project root, run the script below. If GitHub CLI is not signed in, it opens the browser sign-in flow automatically. Confirm that the browser signs in as `mfxvvhdfvf-cloud`; do not paste a password or token into ChatGPT.

   ```bash
   ./scripts/publish-to-github.sh
   ```

The script verifies the authenticated GitHub account and repository, clones the existing repository, creates `market-ai-release` from the default branch if needed (or updates the existing target branch), copies the complete project, commits, and pushes. The source archive itself excludes local secrets, caches and databases. It preserves the repository's existing Git history by working on a clone of the existing repository.

After the push, verify the source tree at:

`https://github.com/mfxvvhdfvf-cloud/market-ai/tree/market-ai-release`

The Android workflow builds a Debug APK and uploads `market-ai-android-debug` as a workflow artifact. The CI workflow runs backend tests, the web build and Android build.


The publisher stages only the overlay changes, refuses staged deletions and common secret/build artifacts, checks whitespace errors, and pushes without force. It does not rewrite existing commits or alter the default branch.
