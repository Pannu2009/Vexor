# LICENCE LOG

| Part | Upstream licence | Status | Credit kept/removed + justification |
|---|---|---|---|
| ScalableLux | LGPL-3.0-only | present in shipped tree; removal verified on copy, pending application | **Kept.** LGPL notice + licence text come off only in the same change that deletes all 33 files from the shipped tree and post-removal grep passes. Not before. |
| FlowSched | MIT | present; removal verified on copy, pending application | **Kept.** MIT notice required while code remains; removed only with the code deletion. |
| RxJava 3.1.8 | Apache-2.0 | present as shaded dependency; orphaned once FlowSched is deleted | **Kept** while the dependency ships. NOTICE entry + dependency line removed together with FlowSched deletion; no Apache-2.0 header stripping anywhere. |
| All other parts | various | untouched by part 1 | All credits/licences retained. |

No licence-clear claim is made for any part.
