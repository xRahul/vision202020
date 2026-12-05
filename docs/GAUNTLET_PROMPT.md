Build two documents — a Technical Design Document (TECH_DESIGN.md) and a Product Design Document (PRODUCT_DESIGN.md) — for the Vision 20-20-20 Android app. The app is a foreground-service-driven 20-20-20 eye-strain timer with strict-mode break enforcement, overlay/notification/tile/widget surfaces, per-boot session persistence, zero network permissions, and reproducible universal APK releases.

The bar is the Google Design Doc Template as exemplified by the Spanner, F1, and Percolator design docs (publicly referenced in their OSDI/SOSP papers and Google Research publications). Fetch the Spanner paper's design doc structure (OSDI 2012, Section 2 "Design Overview"), the F1 paper's schema/transaction design (VLDB 2013), and the Percolator paper's incremental processing architecture (OSDI 2010). Compare our docs against those directly — not against a description of them.

Break this into the smallest pieces that can be improved and judged on their own: problem statement, goals/non-goals, architecture overview with component diagram, data model with state transition diagram, core algorithms (deadline-based timing, natural break detection, clock-restart validation), API contracts (service actions, tile/widget/notification interfaces), persistence schema (DataStore keys, session snapshot codec), failure modes and mitigations (Doze, process death, clock skew, permission denial), security/privacy threat model, rollout/rollout plan, monitoring/observability, and for the product doc: user personas, journey maps, screen specs with state tables, accessibility requirements, platform integration specs (tile, widget, overlay, notification), configuration matrix, release criteria, and competitive positioning. For each piece, fan out a builder and a separate critic with fresh context. The critic opens the real Google design doc examples, puts our section next to Google's blind with labels stripped, says which is better, and names the single biggest remaining gap. Then it goes back to the builder.

The critic should be a harsh critic. Praise is not useful. If ours does not win, it keeps going.

/loop on each piece until the critic picks ours blind. Do not stop before that.

Keep a live progress page updating as the work evolves so I can watch it.

Fan out subagents and ultracode.