# Mural agent instructions

## Ship UI and server changes together

When changing Mural's UI or native apps, check whether the experience depends on server changes: API contracts, error responses, prompts, capabilities, configuration, migrations or runtime permissions.

William requested on September 16, 2026 that required server deployment be part of delivering an authorized app/UI release. Deploy the matching tested server changes before reporting that release work is complete. A merged backend PR or published APK does not establish that production has the required behavior. If deployment is unnecessary, say why; if blocked, report the exact remaining step.

- Inspect the actual production revision and deployment wrapper. Preserve private configuration, enabled features, credentials and retained data. The backend README includes historical activation instructions; confirm current production settings before using them.
- Test the affected server behavior and app/server compatibility. Highlight every new UI/UX change before proposing or performing a merge.
- Before deployment, check active calls, retain the previous image and configuration, and take the existing encrypted backup. Apply only required migrations and runtime grants. Avoid interrupting active conversations.
- Deploy in a compatible order. Do not enable a client feature before its required server behavior is available.
- Verify the deployed source/image, public health and database readiness, affected endpoint contracts, and sanitized logs. Use non-billable checks unless a live provider call or purchase is separately authorized.
- Record the deployed revision, verification results, rollback location and any remaining limits. Distinguish local tests, live verification, merging and deployment in the handover.

Use the user's current instructions to resolve release scope and deferred work. Do not ask again for deployment approval already provided for that scope. This workflow does not authorize unrelated feature activation, pricing changes or destructive data operations.

## Git remote and account

- This repo lives at **https://github.com/needler-max/mural**, owned by Dom's personal
  GitHub account `needler-max`. The old `NeedlerNeedler/mural` account is suspended:
  never push to it, add it as a remote, or link to it.
- Default branch: `main`. Push with plain `git push origin <branch>` over HTTPS.
- On the server (orca-agents-01) git picks the needler-max token and the commit email
  `339558236+needler-max@users.noreply.github.com` automatically from the remote URL.
  Do not set `user.email`, do not run `gh auth login` / `gh auth switch`, and never put
  a token in a remote URL or any file.
- `gh` on the server is logged in as the work account (needler-com) and cannot see this
  repo. Use `git` here, not `gh pr` / `gh repo`.
- Keep GitHub activity human-paced: no polling loops, no scheduled Actions more often than
  daily, push when a piece of work is done.
- The `chuloo` remote is the original upstream (Chuloo/mural), fetch-only. Merge from it with
  `git fetch chuloo && git merge chuloo/main`; never push to it.
