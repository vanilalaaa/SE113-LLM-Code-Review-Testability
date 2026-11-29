V. DISCUSSION

A. Interpretation of the results

RQ1. On the <N_classes> subject classes, the rubric-guided prompt (C2) reached a precision of <P_C2> and a recall of <R_C2>, compared with <P_C1> and <R_C1> for the generic prompt (C1) [results/smells.csv]. <If C2 > C1:> This is consistent with the finding of Liu et al. that LLMs identify refactoring opportunities far more often when the prompt states what to look for [15]: the rubric turns "improve this code" into a short list of concrete signs, and most of the additional true positives of C2 fall in the <category> category. <If C2 <= C1:> Contrary to our hypothesis, the rubric did not improve detection. Inspecting the outputs shows that <explanation from the outputs, e.g. C2 over-reported CPX-1 on long but simple methods>.

The PELA classes act as a control. They were written following Clean Architecture, with time and external services passed in through constructor-injected ports, so the manual labels contain only <n_PELA_smells> smells across the three classes. Every smell an LLM reports on these classes beyond the labels is a false positive, and C1 and C2 produced <FP_C1_PELA> and <FP_C2_PELA> of them, respectively. A review tool that invents problems in well-structured code costs developer time, so this number matters as much as recall.

RQ2. <x/y> C1 refactorings and <x/y> C2 refactorings compiled, and <x/y> and <x/y> passed all existing tests of their class [results/behavior.csv]. <Describe the failures, e.g. changed constructor signatures that broke existing tests.> On the PELA classes, line coverage changed by <dLine> and mutation score by <dMut> relative to the baseline of <line_orig> line coverage and <mut_orig> mutation score [results/metrics.csv]. These deltas are measured with the unchanged, pre-existing test suite. A refactoring that, for example, injects a Clock creates a new point of control, but an old test cannot use it; the benefit appears only when new tests are written against the refactored class. Small or zero deltas therefore show that the refactoring did not harm the existing tests, not that it failed to improve testability.

B. Threats to validity

Construct validity. The rubric covers eight smells in three categories and does not claim to be complete. A reported smell counts as correct when its category matches and its location is within three lines of a manual label, so a correct finding reported at a distant line counts as both a false positive and a false negative. C1 produces free text, which we mapped to rubric categories by hand; the person mapping knew the hypothesis. Coverage and mutation score are measured with the existing tests and thus reflect test adequacy rather than testability directly.

Internal validity. The ground-truth labels were produced by two student annotators who also designed the rubric; disagreements were resolved by a third team member, and initial agreement was <agreement>% [research/LOG.md]. The PELA classes were written by the authors' team, which may make their smells easier for the annotators to see. Each condition was run once at temperature 0; this reduces but does not remove output variability.

External validity. The sample is very small: three classes from a single system (PELA), selected from five candidate classes that already had unit tests. All subjects come from one Java code base written in a Clean Architecture style, and only one model (<model>) was evaluated. The planned SF110 subjects were not evaluated in this version, so the results say nothing about legacy or third-party code, where testability smells are expected to be more frequent.

Conclusion validity. With this sample size we report descriptive statistics only and make no claim of statistical significance; all results are preliminary.

VI. CONCLUSION AND FUTURE WORK

This paper presented a preliminary study of LLM-assisted code review for testability in Java, evaluated on three classes of an existing system. We compared a generic review prompt with a prompt guided by a controllability, observability and complexity rubric, checked whether the proposed refactorings compile and pass the existing tests, and measured coverage and mutation score before and after refactoring. On <N_classes> classes, <one-sentence main RQ1 result>, and <one-sentence main RQ2 result>. The PELA control classes showed <one sentence on false positives>.

Future work will (i) enlarge the sample with the remaining PELA classes and with classes from the SF110 corpus [17], (ii) repeat each run several times and add further LLMs, (iii) generate new tests on the original and refactored code, for example with EvoSuite [17], to measure the testability gain directly, and (iv) compare against rule-based refactoring such as D4T [4]. We plan to submit the extended study to the ICST 2027 New Ideas and Emerging Results track.
