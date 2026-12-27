# Section IV draft (English) — for pasting into SE113_Research_Paper_Group11.docx

> Notes for the team (do not paste):
> - Every number below comes from develop `be7b798`: `research/results/metrics.csv` (baseline re-measured on
>   e9e0a7e, PR #20), `behavior.csv` (PR #18), `label_agreement.csv` (PR #17). `[TODO]` = no data yet; do not
>   fill in estimates.
> - C3 numbers (3 runs on P01, P04, P05): `smells.csv`, `smells_stability.csv`, `behavior.csv`, `metrics.csv`
>   (rows `C3_run1..3`), measured 2026-12-22. Seeded classes (Table VII) and
>   C2 runs 2–3: `smells.csv`, `smells_recall.csv`, `smells_stability.csv`. C1 on the seeded
>   classes uses the mapping of PR #27. C1 runs 2–3 on the original classes use an
>   AI-drafted mapping reviewed by Vy on 2026-12-23 (no changes).
> - Table IV changed after the re-measurement: P01 18/18 (was 17/18), P04 14/14 (was 13/14), total 101/105.
>   Update the table already pasted in Word.
> - The paper currently lists RQ1–RQ4. This draft only covers what the experiment measures (smell detection and
>   behaviour/metric preservation). Map the RQ numbers after the team decides on RQ3/RQ4.
> - Table numbers: Table I and II are taken (related work, subject classes), Table III is the rubric, so this
>   section starts at Table IV. Renumber if needed.

---

## IV. TESTING AND EXPERIMENTAL RESULTS

### A. Measures and analysis plan

**Subjects.** We study five production classes of PELA, a Java 21 / Spring Boot backend (Table II). Each class
already has hand-written JUnit 5 tests. We keep these tests unchanged across all conditions, so any change in the
measures comes from the code under test, not from the tests.

**Coverage and mutation.** For each class we run its own test classes and measure line and branch coverage with
JaCoCo and mutation score with PIT 1.30.2 (default mutator set, pitest-junit5-plugin 1.2.3, one thread). We run
PIT from the command line because the Gradle plugin does not work with Gradle 9. The mutation score is
*detected / total*, where *detected* counts killed, timed-out and memory-error mutants. Test strength is
*detected / (total − not covered)*, i.e. the share of reachable mutants that the tests detect.

**Smell labels.** Two authors labelled the classes independently with the eight-code rubric of Table III, using
one numbered copy of the source code. They agreed on five conventions before labelling: (1) a smell is placed on
the line that shows it, CPX-1 on the method declaration and OBS-2 on the `catch` line; (2) for CPX-1, branches are
`if`, `else if`, `case`, `catch`, `for`, `while` and `?:`, and `&&`/`||` are not counted; the thresholds are more
than 40 lines or more than 6 branches; (3) a `static final` logger is not CTL-4; (4) two different smells on one
line are two labels; (5) the same smell at several places gives one label per place. Disagreements are resolved
by discussion into a final label set.

**Scoring LLM findings.** A finding counts as a true positive if it matches an unmatched final label
of the same smell group (controllability, observability or complexity) within ±3 lines; each label can be
matched once. Controllability and observability smells are line-level issues, but CPX-1 describes a whole method
and is labelled on its declaration line. A complexity finding inside a method body is therefore mapped to the
declaration line of its enclosing method before matching, and complexity findings that map to the same method
count as one prediction. Method boundaries are extracted automatically from the original source; the raw line
numbers in the LLM data are kept unchanged. Unmatched findings are false positives and unmatched labels are false negatives. We report
precision and recall per condition and run. C1 does not use the rubric, so each change it proposes is mapped by hand to a
smell group before scoring; changes outside the rubric are excluded and reported separately. For the seeded classes two authors mapped the
changes independently; before discussion they agreed on the smell group for 43 of 44 grouped changes and on the exact
code for 40 of 44. For runs 2 and 3 on the original classes the mapping was drafted by an AI assistant following the
conventions of run 1 and reviewed by one author. The line of a C1 change is set by the annotators, not by the LLM.

**Seeded classes.** Because the original classes contain only three smells, all CPX-1, we also use copies of P01, P04
and P05 with four seeded smells each (CTL-1, CTL-2, OBS-2 and OBS-3; 12 in total). P04s and P05s also keep the three
natural CPX-1 smells. We report recall on the seeded smells separately from the natural ones. As a sensitivity check
we also count a label as named when the answer contains its exact code, whatever the line. The seeded copies have no
tests of their own, so they are used for RQ1 only.

**Repeated runs.** Every condition is run three times per class with the same prompt and temperature 0. We compare every pair of
runs with the matching rule above and report the mean Jaccard index (matched findings / distinct findings); two
runs that both report nothing count as identical.

**Behaviour preservation.** For each refactored class we check that it compiles and that all original tests still
pass, and then repeat the coverage and mutation measurement. We report differences in percentage points against
the original code, together with killed/total, because a refactoring that adds code changes the denominators.

### B. Baseline of the original code

Table IV shows the measures on the original code.

**TABLE IV. BASELINE OF THE ORIGINAL PELA CLASSES**

| ID | Class | Line | Branch | Mutation | Test strength | Detected/Total |
|---|---|---|---|---|---|---|
| P01 | LockoutPolicy | 100% | 100% | 100% | 100% | 18/18 |
| P02 | AccountStanding | 100% | 100% | 100% | 100% | 3/3 |
| P03 | DuplicatePromptService | 96.2% | 100% | 93.3% | 100% | 14/15 |
| P04 | PromptEmbeddingService | 93.6% | 85.7% | 100% | 100% | 14/14 |
| P05 | WritingGradingService | 96.4% | 100% | 94.5% | 100% | 52/55 |

All values were measured on the same commit as the refactored code (Section IV-E). Line coverage ranges from 93.6%
to 100% and mutation score from 93.3% to 100%. Over the five classes PIT generated 105 mutants and the tests
detected 101 (96.2%). Four mutants are not reached by any test (one in P03, three in P05), which is why the
mutation score of these two classes is below their test strength. The lowest value is the branch coverage of P04
(85.7%). P02 has only three mutants, so its 100% says little.

The existing tests of PELA are therefore already strong. For these classes the main question is whether a
refactoring *keeps* the measures, not whether it raises them.

### C. Agreement of the smell labels

For the three classes reviewed by the LLM (P01, P04, P05) the two annotators agreed on all 3 of 3 smells (100%),
with the same code and the same line, so no adjudication was needed. All three are CPX-1: `backfill()` in P04
(43 lines, 9 branches), and `promptVariables()` (7 branches) and `saveResult()` (45 lines) in P05. P01 has no smell.
Because CPX-1 is decided mostly by counting under fixed conventions, this agreement is expected and should not be
read as agreement on the harder controllability and observability codes, for which neither annotator found a smell.

### D. RQ1: Smell detection

**TABLE V. SMELL DETECTION AGAINST THE FINAL LABELS**

| ID | Cond. | TP | FP | FN | Prec. | Rec. |
|---|---|---|---|---|---|---|
| P01 | C1, run 1 | 0 | 1 | 0 | 0.0 | — |
| P04 | C1, run 1 | 1 | 2 | 0 | 33.3 | 100 |
| P05 | C1, run 1 | 2 | 3 | 0 | 40.0 | 100 |
| All | C1, run 1 | 3 | 6 | 0 | 33.3 | 100 |
| P01 | C1, run 2 | 0 | 1 | 0 | 0.0 | — |
| P04 | C1, run 2 | 1 | 1 | 0 | 50.0 | 100 |
| P05 | C1, run 2 | 1 | 3 | 1 | 25.0 | 50.0 |
| All | C1, run 2 | 2 | 5 | 1 | 28.6 | 66.7 |
| P01 | C1, run 3 | 0 | 1 | 0 | 0.0 | — |
| P04 | C1, run 3 | 1 | 1 | 0 | 50.0 | 100 |
| P05 | C1, run 3 | 2 | 3 | 0 | 40.0 | 100 |
| All | C1, run 3 | 3 | 5 | 0 | 37.5 | 100 |
| P01 | C2 | 0 | 0 | 0 | — | — |
| P04 | C2 | 0 | 0 | 1 | — | 0.0 |
| P05 | C2 | 0 | 0 | 2 | — | 0.0 |
| All | C2 | 0 | 0 | 3 | — | 0.0 |
| P01 | C3 | 0 | 0 | 0 | — | — |
| P04 | C3 | 1 | 0 | 0 | 100 | 100 |
| P05 | C3 | 2 | 0 | 0 | 100 | 100 |
| All | C3 | 3 | 0 | 0 | 100 | 100 |

Prec./Rec. in %; "All" is the micro-average; — = undefined (no findings or no labels).
C2 and C3: each of the three runs gave these same values.

The rubric-guided condition C2 reported no smell in any of the three classes and returned the original code. It
therefore has no false positive, including on the control class P01, but it also missed all three CPX-1 smells
(TP 0, FP 0, FN 3; recall 0/3, precision undefined).

In run 1 the generic condition C1 found all three smells (recall 3/3), each through an extraction refactoring of the long
method: helpers for `backfill()` in P04, and `calculateWordLimit` and `loadStarBands` for `promptVariables()` and
`saveResult()` in P05. Its precision is 3/9 (33.3%). One false positive is a complexity change to `onFailure()` in
the control class P01, a method below the CPX-1 thresholds (13 lines, 4 branches). The other five are changes mapped
to observability: four edits of log statements and the narrowed `catch` in `zoneOf()` of P05, none of which matches
a labelled smell. Most of what C1 did lies outside the rubric: 15 of its 25 changes (such as null checks,
constants, renaming and Javadoc) were mapped to no smell group and are not scored. Whether logging edits count as
observability changes is a mapping judgment; mapped to no group, they would raise C1 precision to 3/5.

Runs 2 and 3 show the same pattern: recall 2/3 and 3/3, precision 2/7 (28.6%) and 3/8 (37.5%). Run 2 misses
`promptVariables()` in P05. The false positives recur in every run: the helper extracted from `onFailure()` in P01, the
exception passed to `log.warn` in P04, and the two log edits and the narrowed `catch` in P05. The mean Jaccard index is
1.0 for P01, 0.78 for P04 and 0.87 for P05.

Matching complexity at the method level matters for C1. With strict line matching, its edits inside the method
bodies no longer meet the labels on the declaration lines, and C1 drops to 1/10 precision and 1/3 recall in run 1, and to 2/9 and 2/3 in runs 2 and 3. C2 is
unaffected because it reported nothing.

The refined rubric condition C3 found all three smells and reported nothing else (precision 3/3, recall 3/3), and it
reported no smell in the control class P01. All three runs gave the same findings (mean Jaccard 1.0 for each class),
on the labelled declaration lines, so strict line matching gives the same result. C3 differs from C2 in two ways:
its CPX-1 definition says that either threshold alone is enough and drops the condition on mixing in infrastructure
calls, and the code is sent with line numbers. We cannot separate the effects of these two changes. The gain should
also be read with care, because C3 was written after we had seen C2 miss these same three smells (Section IV-F).

**TABLE VII. RECALL ON THE SEEDED CLASSES (P01s, P04s, P05s)**

| Cond. | Run | Seeded CTL | Seeded OBS | Seeded total | Natural CPX-1 | Seeded, code named |
|---|---|---|---|---|---|---|
| C1 | 1 | 5/6 | 6/6 | 11/12 | 3/3 | — |
| C1 | 2 | 5/6 | 6/6 | 11/12 | 2/3 | — |
| C1 | 3 | 5/6 | 6/6 | 11/12 | 1/3 | — |
| C2 | 1 | 3/6 | 3/6 | 6/12 | 0/3 | 12/12 |
| C2 | 2* | 2/4 | 2/4 | 4/8 | 0/2 | 8/8 |
| C2 | 3 | 2/6 | 4/6 | 6/12 | 0/3 | 12/12 |
| C3 | 1 | 6/6 | 6/6 | 12/12 | 3/3 | 12/12 |
| C3 | 2 | 6/6 | 6/6 | 12/12 | 2/3 | 12/12 |
| C3 | 3 | 6/6 | 6/6 | 12/12 | 2/3 | 12/12 |

\* The P04s answer of this run was not valid JSON and is not scored; counting it as missed gives 4/12 and 0/3.
"Code named" ignores the line and is a sensitivity check, not the main recall; it is not computed for C1,
which reports no codes.

On the seeded classes C3 found all 12 seeded smells in every run and made no false report (precision 100% in all three
runs). It missed one natural smell, `promptVariables()` in P05s, in runs 2 and 3. Unlike on the original classes, C2 did
report smells here, but only half of the seeded ones at the right place (recall 50% per scored run; precision over all
labels 50.0%, 50.0% and 46.2%). The reason is mostly location, not detection: in every scored answer C2 named the
correct code of all seeded smells. Its line numbers are exact in the 41-line class P01s, but 2 to 10 lines too low in
P04s and 10 to 37 lines too low in P05s. One of the C2 matches (P05s, run 3) is accidental: an OBS-2 finding on line 231
meets the OBS-3 label on line 230. For the seeded smells the advantage of C3 over C2 is thus consistent with sending
numbered code. For CPX-1 it is not only a matter of location: C2 named one of eight natural CPX-1 smells.

The generic condition C1 also does well here. In every run its changes address 11 of the 12 seeded smells; the one it
never touches is the direct `Instant.now()` call in `backfill()` of P04s (CTL-2). Its precision is 87.5%, 92.9% and
80.0%, far above the 28.6% to 37.5% on the original classes, where there is little to find and most scored changes are false
positives. The false positives are again edits to the `catch` and log statements of P05s and an extraction from
`selectWords()`, a method below the CPX-1 thresholds. Another 12 to 13 changes per run fall outside the rubric. C1
addresses the natural CPX-1 smells less consistently (3/3, 2/3 and 1/3). With strict line matching its recall over all
labels is 11/15 in every run, because its extractions start inside the method bodies.

C1 and C2 should not be compared directly on this recall. The C1 lines are assigned by annotators from the code
change, while C2 must report the line itself, and C2 loses its matches on exactly that point. What the data support is
that all three conditions recognise the seeded smells, that C3 reports them at the right line without false positives,
and that C1 fixes most of them together with many unrelated changes.

The findings of C3 are stable: identical in all runs for five of the six classes, with a mean Jaccard of 0.89 for P05s.
C2 is identical on the original classes (no finding) and on P01s, but reaches only 0.80 on P04s (two scored runs) and
0.25 on P05s, where the reported lines move between runs although the reported codes do not.
The scored changes of C1 are identical on P01s and reach a mean Jaccard of 0.83 on P04s and 0.76 on P05s.

### E. RQ2: Behaviour and measures after refactoring

Table VI reports, for each refactored class, whether it compiles, how many of the original tests still pass, and
the change in coverage and mutation score against the original code. Coverage and mutation are measured only when
all original tests pass.

**TABLE VI. BEHAVIOUR PRESERVATION AND CHANGE IN MEASURES (C1 / C2 / C3)**

| ID | Cond. | Compiles | Tests passed | ΔLine | ΔBranch | ΔMut. | Det./Tot. |
|---|---|---|---|---|---|---|---|
| P01 | C1 | yes | 11/17 | — | — | — | — |
| P01 | C2 | yes | 17/17 | 0.0 | 0.0 | 0.0 | 18/18 |
| P04 | C1 | yes | 7/7 | +1.9 | +1.8 | −4.5 | 21/22 |
| P04 | C2 | yes | 7/7 | 0.0 | 0.0 | 0.0 | 14/14 |
| P05 | C1 | yes | 24/24 | −3.2 | −8.9 | −5.3 | 50/56 |
| P05 | C2 | yes | 24/24 | 0.0 | 0.0 | 0.0 | 52/55 |
| P01 | C3, run 1 | yes | 17/17 | 0.0 | 0.0 | 0.0 | 18/18 |
| P01 | C3, run 2 | yes | 17/17 | 0.0 | 0.0 | 0.0 | 18/18 |
| P01 | C3, run 3 | yes | 17/17 | 0.0 | 0.0 | 0.0 | 18/18 |
| P04 | C3, run 1 | yes | 7/7 | +1.1 | +1.8 | 0.0 | 20/20 |
| P04 | C3, run 2 | yes | 7/7 | +0.7 | +1.8 | 0.0 | 19/19 |
| P04 | C3, run 3 | yes | 7/7 | +1.2 | +3.2 | 0.0 | 22/22 |
| P05 | C3, run 1 | yes | 24/24 | +0.4 | 0.0 | +1.1 | 66/69 |
| P05 | C3, run 2 | yes | 24/24 | +0.3 | 0.0 | +1.0 | 64/67 |
| P05 | C3, run 3 | yes | 24/24 | +0.2 | 0.0 | +0.6 | 59/62 |

Δ in percentage points against Table IV; Det./Tot. = detected/total mutants of the refactored class.

All six C1 and C2 classes compile. C2 left the code unchanged, so it keeps every test and every measure. C1
rewrote all three classes (from 35 to 58, 103 to 182 and 281 to 388 lines) and broke the behaviour of one of them:
in P01, 6 of the 17 original tests fail. For the two C1 classes that keep their tests, coverage moves in both
directions but the mutation score drops in both: from 100% to 95.5% in P04 and from 94.5% to 89.3% in P05. The new
code adds mutants (14 to 22 in P04, 55 to 56 in P05) that the unchanged test suite does not detect, and in P05 one
more mutant is not reached by any test (3 to 4) and branch coverage falls by 8.9 points. In other words, the
generic review produced code that the existing tests check less thoroughly than the original.

All nine C3 outputs compile and pass every original test. C3 returned P01 unchanged and refactored P04 and P05 in
every run. The findings are identical between runs but the code is not: the P04 and P05 outputs differ in all
three runs (117 to 129 and 304 to 332 lines). No measure drops in any run. In P04 all mutants are still detected
although their number grows from 14 to between 19 and 22. In P05 the mutation score rises by 0.6 to 1.1 points, but
this is an effect of the denominator: the same number of mutants (three) is not covered before and after, while the
total grows from 55 to between 62 and 69, and test strength stays at 100%. The gains should therefore not be read as
better tests; the result is that C3 changed the code without weakening what the existing tests check. Fig. 2 shows
the change in mutation score per class and condition (C3: mean of three runs).

Behaviour and measures were taken for run 1 of C1 and C2 only; runs 2 and 3 of these conditions are used for RQ1.

*Example (P01, C1).* The original compact constructor rejects invalid arguments with one message:

```java
if (maxAttempts < 1 || window.isNegative() || ...) {
    throw new IllegalArgumentException("Invalid lockout policy");
}
```

C1 split the check and changed the messages:

```java
if (maxAttempts < 1) {
    throw new IllegalArgumentException("maxAttempts must be at least 1, but got: " + maxAttempts);
}
```

The parameterized tests UT-AUTH-34..39 assert the message `"Invalid lockout policy"`, so all six fail. The change
is plausible as a readability improvement, but it alters an observable part of the class contract, and the
original tests reject it. P01 has no labelled smell, so this change is not motivated by testability.

### F. Threats to validity

*Internal validity.* The ground truth comes from two annotators and contains only three smells on the
original classes, all CPX-1, so recall there is computed on a very small set. The controllability and observability
codes are covered only by the 12 seeded smells. The
±3-line matching rule and the group-level matching may count a finding as correct when it points at a nearby but
different construct. C1 findings are mapped to smell groups by hand, which adds a judgment step that C2 and C3
do not have. The mapping covers only the changes that C1 lists in its own summary; on the seeded classes a comparison of
the code found 61 further changes that C1 did not mention and that are not scored. For runs 2 and 3 on the
original classes the mapping was drafted by an AI assistant and checked by one author, not made by two independent
annotators, so it may be biased towards the draft. C3 was written after the C2 results on the same three classes were known, and its changes target the smell
that C2 missed. Its scores on these classes are therefore optimistic and need confirmation on code that was not
used to design the prompt.

*Construct validity.* Coverage and mutation score measure the existing tests, not how easily new tests can be
written. A refactoring can improve testability without changing these numbers, and adding code changes their
denominators. Mapping complexity findings to the method level is a scoring choice; as a sensitivity check we also
score with strict line matching, which lowers C1 in run 1 from 3/9 to 1/10 precision and from 3/3 to 1/3 recall.

*External validity.* We study five classes of one project, and only three were sent to the LLM. PELA already
follows a ports-and-adapters design with injected clocks and ids, so it has few smells and the results may not
carry over to legacy code. We used one model (gemini-3.8-flash) at temperature 0 with three
runs per condition, which shows some of the variation between runs but is too few for a statistical test. The seeded
smells were written by the authors from the same rubric that the prompts contain, so they are easier to recognise than
smells in real code.

*Reliability.* Prompts, the output schema, labels, scripts and raw PIT/JaCoCo reports are stored in the
replication package (`research/`), and every run is recorded in `research/LOG.md` with the commit it measured.
