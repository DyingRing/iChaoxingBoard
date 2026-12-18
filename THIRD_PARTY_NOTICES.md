# Third-party notices

This project is licensed under GPL-3.0-only. The following open-source projects and resources were referenced or included during development. Only protocol paths, page structures, state machines and product decisions were borrowed — no incompatible-licensed code was copied.

## Included resources

- [chaoxing-fanya](https://github.com/ymylive/chaoxing-fanya) — Chaoxing session, chapter task, video/document/reading/quiz handling, and the static `font_map_table.json` resource included at `server/src/chaoxing/data/font_map_table.json`. Distributed under GPL-3.0, consistent with the upstream project.
- [fogtape/nodejs-mobile](https://github.com/fogtape/nodejs-mobile) — Node.js 24.22.1 LTS full Android runtime (`libnode.so` + headers) downloaded at build time, not vendored into the repository.

## Interface and design references

- [ICPC Workbench](https://github.com/ZF3373/icpc-workbench) — dashboard, planning, calendar and sync-observability ideas.
- [chaoxing-todo-dashboard](https://github.com/liulvyuan/chaoxing-todo-dashboard), [chaoxing-homework-hub](https://github.com/shiliu153/chaoxing-homework-hub), [chaoxing-list](https://github.com/Cooanyh/chaoxing-list) — interface references for assignments, exams, timetables, notices and classroom activities.
- [Khihl-lucky/ChaoXing-AutoAnswer](https://github.com/Khihl-lucky/ChaoXing-AutoAnswer) — image-question and multimodal prompting ideas.
- [3462974075-jpg/chaoxing-homework-assistant](https://github.com/3462974075-jpg/chaoxing-homework-assistant) — image OCR prompting ideas.
- [tzg-nz/ChaoxingAuto](https://github.com/tzg-nz/ChaoxingAuto) — protocol and form-field references for independent homework pages.

## Recent survey (2026-12)

- [CN-MRZZJ/bistu-chaoxing-skill](https://github.com/CN-MRZZJ/bistu-chaoxing-skill) — semester context and agenda grouping.
- [Han-maker-wp/chaoxing-mcp](https://github.com/Han-maker-wp/chaoxing-mcp) — HTTP session handling and cookie refresh.
- [unraous/uxuescript](https://github.com/unraous/uxuescript) — failed-batch retry and rate limiting.
- [qintaiyang/PassChaoxing](https://github.com/qintaiyang/PassChaoxing) — mobile protocol index (cross-check only).
- [suyu-ops/chaoxing-question-exporter](https://github.com/suyu-ops/chaoxing-question-exporter) — current question types, page structures, `.aiArea` quiz layout, reading-comprehension expansion, mobile `.Py-mian1` layout.
- [huxuezha/chaoxing-toolkit](https://github.com/huxuezha/chaoxing-toolkit) — server-side `isPassed` verification and resume-after-failure.
- [szdjf/xxt_auto](https://github.com/szdjf/xxt_auto) — submit-confirmation gate concept.
- [YZH0831/xuexitong-auto-study](https://github.com/YZH0831/xuexitong-auto-study) — font deobfuscation fallbacks.

If you redistribute this repository or a modified version, keep this notice and the root `LICENSE` file.
