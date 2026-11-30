# AI PR and CI review pilot

This advisory pilot is separate from the Singulo CI and releases. It reads a
bounded text excerpt of the PR and completed job results from the matching
CI attempt. Its deterministic CI section shows the target branch, quick or
full lane, recognized step outcomes and the first failing step number.
An unlisted, skipped, or failed step is not a pass. A green quick lane is
not a release check. It does not execute PR code, read raw logs or artifacts, post
PR comments, approve, merge, publish, or set any required check. The result
is in the Actions run summary, which is public on this repository.
Treat the report as a prompt for human investigation, not a release gate.

## Trial run

1. Put a restricted key from the credited OpenAI API project in the
   repository's GitHub Actions secret named `OPENAI_API_KEY`. Never paste
   the key in a PR, issue, or this repository. No key is required to dry-run
   collection, and no API call is made if the secret is absent.
2. Install the pilot on the default branch, then manually run **AI PR and CI
   review (pilot)** with a same-repository PR number and its completed CI
   run ID. Known replay: PR **106**, CI run **46361630240**.
3. Keep `SINGULO_AI_REVIEW_AUTO` unset initially. After evaluating several
   pilot reports, set the repository variable to `true` to run on completed
   validation for open same-repository PRs. Forks, stale commits, rerun
   attempts and the secondary validation lane are skipped. Remove the
   variable to turn automatic use off.

Each review sends at most 24 KB of selected textual patches plus small CI
metadata to the Responses API, with storage disabled and a 1,500-output-token
limit. Sensitive-looking paths and common credential patterns are skipped,
not a guarantee that every possible secret is detected. Only use the pilot
for code authorized to be sent to that API project. Large or binary files,
unrecognized CI workflows, actual logs, and tests outside the listed jobs
are not reviewed. CI jobs use the reported conclusions, not model guesses;
results apply to the tested head, and base advancement can make them stale.
No tool calls or API retries are enabled. A token limit is not a monthly
spend cap; use project-level alerts and turn off automatic runs if needed.
