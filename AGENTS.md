# AGENTS.md — OffLoad (TUES PBL 2026-2027)

Насоки за всеки AI агент (Claude Code, Codex и др.), който продължава работата по това хранилище.
Последна актуализация: **26.12.2026**.

## 1. Какво е това хранилище

- **Ученик:** Боян Георгиев, 11А клас, №5 — ТУЕС, проектно-базирано обучение (PBL) 2026-2027.
- **Проект:** **OffLoad** — desktop платформа, която делегира тежки задачи (тестове, обучение на модели, симулации, build-ове) от coding сесия в Claude Code / Codex към собствените и екипните машини на потребителя.
- **Каноничното repo:** https://github.com/TUES-PBL-2026-2027/11A_5_Boyan_Georgiev (по шаблона на организацията `<клас>_<номер>_<Име>_<Фамилия>`).
- **Произход:** пренесено с пълната история от личното `boyanbgeorgiev/tues` на 23.12.2026. Commit-ите от ChatGPT чата (`69305b3`, `06e82d9`) са същите и тук. Нова работа се push-ва **само тук**.
- **Пълен контекст:** [docs/chatgpt-context.md](docs/chatgpt-context.md) е дословното копие на ChatGPT чата „Валидиране на стартъп идея“ (решения 11–34 и планът за Фаза 2). Прочети го преди да започнеш.

### Структура

| Път | Съдържание |
|---|---|
| `offload/README.md` | Входна точка към цялата документация (Спецификация 1.3, 22.12.2026) |
| `offload/docs/decisions.md` | Всички продуктови решения 11–20 и 23–46 с критерии за приемане (35–46 са от Фаза 2) и отворените въпроси |
| `offload/docs/OffLoad-Product-Brief-v0.1.md` | Решения 1–10 (изходна концепция) |
| `offload/docs/engineering.md` | Техническа спецификация: C1, протокол за предаване, алгоритъм за избор на машина, състояния, права, **какво липсва в схемата** |
| `offload/docs/OffLoad-PRD.md` | PRD с критерии за приемане F01–F34 |
| `offload/docs/spec-sheet.md`, `workflow.md`, `example-plan.json` | Обхват и приоритети, потребителски поток, примерен execution plan |
| `offload/docs/market.md`, `business.md`, `launch.md` | Пазар, бизнес модел, план за 10 седмици (замразени засега) |
| `offload/Offload-Schema.sql` | PostgreSQL схема от Фаза 1 (13 таблици + trigger `check_dispatch`) |
| `offload/Offload-Plan.pdf`, `Offload-Data-Model.pdf` | Предадените материали от Фаза 1 (план, E/R модел) |
| `offload/prototype/` | Интерактивен HTML UI прототип (симулация, без backend) + UX сценарий |
| `offload/validation/` | Икономически калкулатор, протокол за пилот, `runs.csv` |
| `bazi danni/` | Отделни упражнения по Бази данни (pg-lesson, домашни). Не са част от OffLoad, не ги пипай без причина |
| `docs/chatgpt-context.md` | Дословният ChatGPT контекст |

## 2. Задания и срокове (Classroom)

| Фаза | Състояние | Срок | Бележки |
|---|---|---|---|
| Фаза 1 — Моделиране | ✅ Предадена | — | План, E/R модел, PostgreSQL схема (`offload/Offload-*`) |
| **Фаза 2 — Code: Backend имплементация** | ⏳ **Текуща** | **28.12.2026** | 6 точки, преподавател Kaloyan V. Angelov. Целият код трябва да е в GitHub. В Classroom се предава **само линкът към repo-то** (горния URL) |
| Следващи фази | Неизвестни | — | Ще бъдат обявени в Classroom. Добави ги тук, когато излязат |

### ⚠️ Процесна оценка по ООП (задължително)

Преподавателят изрично предупреди: **„не правете проектите в един ден с един промпт с един къмит“**. Историята на commit-ите се оценява за оформянето по практика. Затова:

- Работи **итеративно, модул по модул**: функционалност → класове → имплементация → тестове → проверка → refactor → **commit**.
- Малки, смислени commit-и с ясни съобщения за реално завършени стъпки. **Не** генерирай целия backend наведнъж, за да го нарежеш изкуствено на commit-и после.
- Боян трябва да разбира и да може да защити всяко архитектурно решение. Обяснявай решенията и ги записвай в документацията.
- Не прави commit/push, освен ако потребителят не е поискал.

## 3. Продуктови цели (кратко)

OffLoad прави компютрите на потребителя да изглеждат като една система. Потокът:
1. Работиш в Claude Code / Codex. OffLoad разпознава тежка операция (изрично, по препоръка на агента или прозрачно; решение 29).
2. Анализира проекта, зависимостите и машините и генерира execution plan с граф (30).
3. Показва разпределението, времето и трансфера. **Човекът винаги одобрява преди старт.**
4. Машините изпълняват независимо, резултатът се връща в сесията, измерванията подобряват бъдещите прогнози (17).

## 4. Архитектура и ключови решения

- **Сега: координатор + изпълнители (решение 40).** Един Spring Boot + PostgreSQL координатор, а всяка машина сама взима работа от него. C1 остава крайната цел.
- **C1 — Pure Peer-to-Peer (решение 11).** Всяка машина има собствен агент, опашка и история. Няма задължителен централен сървър, регистрация или интернет. C2 (централен координатор) и C3 (Raft/кворум) са отхвърлени за прототипа.
- **Основно правило:** загубата на връзка **не** означава прекратяване на изпълнението. Не пускай дублиращо изпълнение на друга машина само защото връзката е паднала.
- **Статуси на задача:** Preparing → Transferring → Accepted → Queued → Running → (Connection lost / Checkpointed) → Completed / Failed / Cancelled. Индикаторът **„Safe to disconnect“** се показва, когато всички нужни машини са приели работата.
- **Решения 23–34:** Windows, Linux и macOS (23). Всички типове задачи (24). Комбиниран контрол на ресурсите: CPU %, RAM, GPU, график, батерия, приоритет, макс. паралелни задачи (25). Всички методи за свързване: LAN, QR/код, акаунт, CLI (26). Граф на плана, после визуален редактор (27). Checkpoint-based migration (28). Делегиране D (29). Интелигентност A+B+C+D (30). Контекст C+D със строг контрол (31). При недостиг на ресурси: изчакване или собствена облачна машина, без автоматично създаване (32). Адаптивен dashboard + command palette (33). Стандартно desktop приложение, без tray и глобални shortcuts. Фоновият изпълнител е отделна услуга (34).
- **Отворени/отложени:** лиценз (20), решения 21–22, крайна локална БД за desktop-а (SQLite е кандидат), името „OffLoad“ (Imbue има проект Offload).
- Детайли: `offload/docs/decisions.md` и `offload/docs/engineering.md`.

## 5. Фаза 2 — Backend (текущата работа)

### Стек (потвърден от Боян на 23.12.2026)

Java 21 · Spring Boot 4.2.1 · PostgreSQL 18 · Spring Data JPA / Hibernate · Flyway · REST · OpenAPI/Swagger (предстои) · JUnit + Mockito + Testcontainers · Docker Compose · Maven (wrapper `./mvnw`).

**Защо:** в училище в момента учат Java и PostgreSQL. Spring Boot позволява бързо добавяне на нови функции по-късно.

**Setup-ът е направен (23.12.2026)** в `offload/backend/`: генериран от Spring Initializr, Flyway `V1__initial_schema.sql` е точно копие на `Offload-Schema.sql` без BEGIN/COMMIT, `docker-compose.yml` пуска PostgreSQL на **localhost:5433**, пакетите са по функционалност, тестовете с Testcontainers минават. Как се пуска: `offload/backend/README.md`.

**Среда на Боян (Fedora 44):** системно има само Java 25 JRE, без `javac`. Temurin JDK 21 е в `~/.jdks/jdk-21.0.13.1+2`, затова преди `./mvnw` задай `export JAVA_HOME=~/.jdks/jdk-21.0.13.1+2`. Алтернатива: `sudo dnf install java-25-openjdk-devel`.

Backend-ът се проектира като **самостоятелна услуга**, която по-късно може да работи на всяко устройство (C1). PostgreSQL е за тази фаза. Изборът на локална БД за desktop-а остава отворен.

### Обхват

Personal/Enterprise пространства · потребители, роли (owner/admin/operator) и права · регистрация на машини · обновяване на CPU/GPU/RAM/VRAM ресурси · проекти и версии (snapshots) · задачи (run) и подзадачи (step) · зависимости между стъпките · автоматичен избор на машина + ръчно назначаване · одобрение на изпълнение · опашка · старт / отказ / повторение (attempt) · резултати и история.

### ООП дизайн (за реално приложение на полиморфизъм, Strategy, DI, SOLID)

```
«interface» SchedulingPolicy { selectMachine() }
    ├─ ResourceBasedPolicy
    ├─ EstimatedTimePolicy
    └─ ManualPolicy
RunService { createRun(), approveRun(), cancelRun(), retryRun() }
«interface» StepExecutor { execute(), cancel() }
    ├─ ProcessExecutor
    └─ AgentExecutor
```

### Изходна база данни

`offload/Offload-Schema.sql`: `workspace`, `member`, `machine`, `project`, `sync_rule`, `object_ref`, `snapshot`, `snapshot_file`, `run`, `step`, `dependency`, `attempt`, `result`. Уникални частични индекси: един активен опит на стъпка, един победител, един активен слот на машина. Trigger `check_dispatch` изисква одобрение и завършени зависимости. Пренеси я като първа Flyway миграция (`V1__...`).

**Известен пропуск, който е бизнес логика:** схемата позволява старт на задача върху **деактивирана машина с нулеви свободни ресурси**. Валидирай `enabled`, свежестта на `last_seen` и ресурсите в service слоя и го покрий с тест. Други липсващи гаранции са в таблицата в края на `engineering.md` (plan_digest, approval_event, cancel_requested_at и др.). Добавяй ги само при нужда.

### План по дни (от чата; 22.12 е пропуснат и се изпълнява на 23.12)

| Дата | Работа | Очакван резултат |
|---|---|---|
| 22–23.12 | ✅ Project setup (Maven, Spring Boot), Docker Compose + PostgreSQL, Flyway V1 от съществуващата схема | Стартиращо приложение и база |
| 23.12 | ✅ Domain models, repositories, workspace и machine services | Управление на машини и ресурси |
| 24.12 | ✅ Projects, snapshots, runs, steps, dependencies (направено на 25.12) | Създаване и валидиране на задачи |
| 25.12 | ✅ Scheduling engine (SchedulingPolicy) и resource management | Автоматично разпределение |
| 26.12 | ✅ Execution engine, queue, retries, cancellation | Работещ жизнен цикъл на задача (направено на 25.12) |
| 27.12 | ✅ Integration tests (Testcontainers), OpenAPI, edge cases | Завършен и проверен backend (направено на 25.12) |
| 28.12 | Финален преглед, README за стартиране, резерв | Линк към repo-то в Classroom |

Кодът е в `offload/backend/` (Maven проект), отделно от документацията. Пакетите са под `bg.tues.offload`: `common`, `workspace`, `machine`, `project`, `run`, `scheduling`, `execution`, `worker`, всеки с подпакети `domain/repository/service/web`, когато се появят класове.

### Извън обхвата до 28.12

Desktop UI и дизайн · реален P2P networking и NAT traversal · интеграции с Claude Code / Codex · AI orchestration · персонализиран модел за прогнозиране · checkpoint migration · cross-platform installers. Архитектурата трябва да позволи добавянето им без пренаписване на бизнес логиката.

## 6. Следващи стъпки (в ред)

1. ✅ Стекът е потвърден. ✅ Setup-ът (Spring Boot, Docker Compose, Flyway V1, пакети, тестове) е направен.
2. ✅ 23.12: `workspace` (пространства, членове, роли, решения 35–36) и `machine` (регистрация, heartbeat, включване/изключване, `Machine.canAccept`) са готови с REST и 46 зелени теста. Общото е в `common`: `GlobalExceptionHandler` (RFC 9457), `ApiHeaders.ACTOR` (`X-Actor`, временно вместо автентикация), `ClockConfig`.
3. ✅ 24–25.12 (направено на 25.12): `project` (проекти, обекти по SHA-256, неизменими snapshots с проверка на пътищата), `run` (`createRun` с валидиране на графа и идемпотентен `requestKey`, `approveRun`, видимост по роли; решения 37–38) и `scheduling` (`SchedulingPolicy` с `ManualPolicy`, `ResourceBasedPolicy`, `EstimatedTimePolicy`, общ базов клас `AutomaticPolicy`, `SchedulerService`; решение 39). 110 зелени теста.
   ✅ 26–27.12 (направено на 25.12): миграция `V2`, `execution` (`claim`, `renew`, `complete`, `confirm-stopped`; `StepExecutor` с `ProcessExecutor` и `AgentExecutor`), `cancelRun` и `retryRun`, изведени състояния (`RunProgress`), съхранение на файлове по хеш, `worker` (изпълнителят на всяка машина, `java -jar ... worker`), Swagger UI. Решения 40–46. 146 зелени теста, вкл. истински изпълнител през HTTP. Проверено на живо и при спрян координатор.
   ✅ 26.12: ключ за всяка машина и отделен порт 8082 само за изпълнители (решение 49), поправки за Windows. 162 зелени теста.
   Остава за backend-а: вход за хора (преди отваряне на 8080 към мрежа, решение 46), правила за папки (F04, таблицата `sync_rule` още няма код), `plan_digest`.
4. Продължи по плана по дни с отделен commit за всеки завършен и тестван модул.
5. Преди 28.12: README с инструкции за стартиране (`docker compose up`, `mvn test`), Swagger UI, зелени тестове. Боян предава URL-а в Classroom.
6. След 28.12: върни се към техническия стек на desktop/P2P частта (networking, execution engine, context engine, AI architecture, security, design system), според `docs/chatgpt-context.md`.

## 7. Конвенции

- Документацията е на български. Кодът, идентификаторите и commit съобщенията са на английски.
- Всяко ново продуктово решение се записва в `offload/docs/decisions.md` с дата, наблюдение и критерий за преразглеждане.
- Не качвай тайни (`.env`, ключове, credentials).
- Поддържай този файл актуален, когато се промени фаза, срок или ключово решение.
