# Job graphs in the Releases tab

## Why

To see how far a release has got, and which job holds it up, without opening GitHub. (The reason is our reading of the
request, not something that was said.)

## What it does

- Every run the tab lists can fold out into its jobs, top to bottom, with a line from each to those which need it.
  Unfinished and failed runs start open, the others folded.
- Tapping a run folds it, and an icon on it opens it on GitHub. Tapping a job opens that job, or the run's page if it
  waits for approval or hasn't started, as that's where it's approved.
- A job says its state and how long it took. One which runs in several variants is one box with their number. It has
  failed as soon as one of them has. The jobs of a reusable workflow show as themselves, such as `bundle / artefacts`.
- A line which only repeats a longer way round is left out.
- If the workflow's file can't be read, the jobs show without lines.

## How

- **States:** GitHub's API lists a run's jobs, but neither what they need nor those which can't start yet.
- **Dependencies:** they're only in the workflow's file. The server reads it, and the reusable workflows it calls from
  the same repository, as of the run's commit, and finds each job by its name. A name with an expression in it matches
  whatever GitHub made of that. A reusable workflow in another repository isn't read, so its jobs are one box each.
- **To the app:** by an RPC call of their own. Apps which don't know it yet would fail on a new field in a run.
- **Updates (decided):** by webhook, not polling. GitHub's Workflow job event comes when a job is queued, starts, waits
  for approval and finishes. That also replaces the poll there was for approvals. What a lost delivery missed is caught
  by the read of everything each 15 minutes.

## By hand

Tick the **Workflow job** event of Devi's GitHub App before this is deployed. Without it, an unfinished run's jobs and
its wait for approval are up to 15 minutes late. The permission it needs, to read actions, is there already.

## Approaches

1. **Top to bottom, folding (picked).** Fits a phone without scrolling sideways, as a release has at most three jobs
   beside each other.
2. **Left to right, as GitHub draws it.** Four steps don't fit across a phone.
3. **Every graph always open.** Saves a tap, but makes the tab several times as long.
