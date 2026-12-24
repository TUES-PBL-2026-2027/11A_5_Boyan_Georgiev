# OffLoad Backend

Spring Boot услуга с бизнес логиката на OffLoad (ПБО, Фаза 2).

| Компонент | Версия |
|---|---|
| Java | 21 (компилира се с `release 21`) |
| Spring Boot | 4.2.1 (Spring Web MVC, Spring Data JPA, Validation, Actuator) |
| База данни | PostgreSQL 18 (локално през Docker Compose) |
| Миграции | Flyway (`src/main/resources/db/migration`) |
| Build | Maven през wrapper-а `./mvnw` (не е нужно Maven да е инсталиран) |
| Тестове | JUnit 5 + Testcontainers (истински PostgreSQL в Docker) |

## Изисквания

- **JDK 21 или по-нов.** Нужен е пълен JDK с `javac`, не само JRE. Например:
  - `sudo dnf install java-25-openjdk-devel` (Fedora; JDK 25 компилира към Java 21), или
  - Temurin 21, разархивиран в `~/.jdks`, и `export JAVA_HOME=~/.jdks/jdk-21...`.
- **Docker** с Docker Compose, за базата и за тестовете.

## Стартиране

Всички команди са от тази папка (`offload/backend`).

```bash
# 1. Пусни PostgreSQL (localhost:5433, база/потребител/парола: offload)
docker compose up -d --wait

# 2. Пусни приложението. Flyway прилага миграциите автоматично при старт.
./mvnw spring-boot:run

# 3. Проверка
curl http://localhost:8080/actuator/health      # → "status":"UP"
```

Спиране: `Ctrl+C` за приложението и `docker compose down` за базата. `docker compose down -v` изтрива и данните.

Връзка към базата с psql или pgAdmin: `localhost:5433`, база `offload`, потребител `offload`, парола `offload`. Или:

```bash
docker exec -it offload-postgres psql -U offload -d offload
```

### Тестове

```bash
./mvnw test
```

Тестовете стартират собствен временен PostgreSQL контейнер (Testcontainers), прилагат миграциите и проверяват схемата. Не зависят от базата на `docker compose`.

### Настройки

`src/main/resources/application.yml` чете стойностите от променливи на средата с разумни стойности по подразбиране:

| Променлива | По подразбиране |
|---|---|
| `OFFLOAD_DB_URL` | `jdbc:postgresql://localhost:5433/offload` |
| `OFFLOAD_DB_USER` / `OFFLOAD_DB_PASSWORD` | `offload` / `offload` |
| `OFFLOAD_PORT` | `8080` |
| `OFFLOAD_MACHINE_STALE_AFTER` | `30s` (след колко време без heartbeat машината не получава нова работа) |
| `OFFLOAD_DB_PORT` (за `docker compose`) | `5433` |

Порт 5433 е избран, за да не се засича с друг локален PostgreSQL на 5432 (например от упражненията по БД).

## REST API

Всяка заявка носи header `X-Actor` с името на този, който действа. Това е съзнателно опростяване за Фаза 2, докато няма истинска автентикация. Грешките се връщат като `application/problem+json` (RFC 9457): 400 при невалиден вход, 403 при недостатъчна роля, 404 при липсващ ресурс или ресурс, до който нямаш достъп, 409 при конфликт, 422 когато заявката е валидна по форма, но съдържанието ѝ не се връзва (непознати обекти, невалиден граф).

| Метод и път | Какво прави | Кой може |
|---|---|---|
| `POST /api/workspaces` | Създава пространство (`name`, `kind`: `PERSONAL`/`ENTERPRISE`). Създателят става owner | всеки |
| `GET /api/workspaces/{ws}` | Данни за пространството | член |
| `GET /api/workspaces/{ws}/members` | Членовете и ролите им | член |
| `POST /api/workspaces/{ws}/members` | Добавя член (`actor`, `role`: `OWNER`/`ADMIN`/`OPERATOR`). Само в enterprise пространство (решение 35) | owner: всяка роля · admin: само operator (решение 36) |
| `POST /api/workspaces/{ws}/machines` | Регистрира машина (`name`, `resources`: `cpuFree`, `ramFreeMib`, `gpus[{model, vramFreeMib}]`, `environments[]`) | owner, admin |
| `GET /api/workspaces/{ws}/machines`, `.../machines/{name}` | Машините и последно отчетените им ресурси | член |
| `PUT /api/workspaces/{ws}/machines/{name}/resources` | Heartbeat: текущите свободни ресурси, `lastSeen` става „сега“ | член (опростяване до идентичност на машините) |
| `POST .../machines/{name}/disable`, `.../enable` | Изключва машината от разпределението или я връща | owner, admin |
| `GET .../machines/{name}/availability?cpu=&ramMib=&vramMib=&env=` | Може ли машината да поеме стъпка с тези изисквания сега и ако не, защо | член |
| `POST /api/workspaces/{ws}/projects` | Създава проект (`id` като `vision`, `name`) | owner, admin |
| `GET /api/workspaces/{ws}/projects`, `.../projects/{id}` | Проектите | член |
| `POST /api/workspaces/{ws}/objects` | Регистрира съдържание на файл (`sha` = SHA-256, `byteCount`, `locator`). Повторение със същия размер връща 200, с различен 409 | член |
| `POST .../projects/{id}/snapshots` | Неизменима версия (`id` като `S17`, `files[{path, sha}]`). Пътищата са относителни, без `..`. Всеки `sha` трябва да е регистриран, иначе 422 | член |
| `GET .../projects/{id}/snapshots`, `.../snapshots/{sid}` | Версиите (най-новата първа) и файловете на една версия | член |
| `POST /api/workspaces/{ws}/runs` | Предлага задача: `projectId`, `snapshotId`, `requestKey` (UUID), `goal`, `resultMode` (`ARTIFACTS`/`PATCH`/`APPLY`), `steps[{seq, kind, machine, requires[], spec}]`, `policy` (`ESTIMATED_TIME` по подразбиране или `RESOURCE_BASED`). `machine` е по избор. Отговорът 201 съдържа `placements`: коя машина и защо. Повторение със същия ключ връща 200 (решение 38) | член |
| `GET /api/workspaces/{ws}/runs`, `.../runs/{id}` | Задачите (най-новата първа) и една задача със стъпките ѝ | операторът своите, owner/admin всички (решение 37) |
| `POST .../runs/{id}/approve` | Одобрява задачата. Само след това стъпките могат да започнат (trigger `check_dispatch`) | заявителят, owner, admin |

Графът на задачата е валиден, когато номерата на стъпките са уникални и всяка зависимост сочи към съществуваща **по-ранна** стъпка. Така цикъл е невъзможен (същото правило като `CHECK (requires_seq < seq)` в схемата). Всички грешки в графа се връщат наведнъж в `detail`.

### Избор на машина (решение 39)

Всяка стъпка без `machine` получава машина от `SchedulingPolicy` (Strategy pattern, пакет `scheduling`):

| Политика | Как избира |
|---|---|
| `MANUAL` | Използва се, когато стъпката посочва машина. Проверява отново всички ограничения на тази машина |
| `RESOURCE_BASED` | Машината с най-малко стъпки от същия план, после с най-много свободен CPU и RAM, после по име |
| `ESTIMATED_TIME` | Медианата от последните успешни опити на същия профил на тази машина плюс вече планираната работа там. Под 3 измервания: ниска увереност и избор като `RESOURCE_BASED` |

Ресурсите на няколко машини никога не се събират за една стъпка. Ако нито една машина не става, отговорът е 422 с причината за всяка машина.

Машината може да поеме стъпка само ако е включена, е изпратила heartbeat в последните 30 s (`OFFLOAD_MACHINE_STALE_AFTER`) и има достатъчно CPU, RAM, VRAM на **един** GPU и нужните среди. Схемата от Фаза 1 не гарантира това, затова проверката е в `Machine.canAccept`.

```bash
curl -X POST localhost:8080/api/workspaces -H 'X-Actor: boyan' \
     -H 'Content-Type: application/json' -d '{"name":"TUES team","kind":"ENTERPRISE"}'
```

## Структура

```
offload/backend
├── docker-compose.yml               локален PostgreSQL
├── pom.xml, mvnw                    Maven build
└── src
    ├── main/java/bg/tues/offload
    │   ├── OffloadBackendApplication.java
    │   ├── common/        общи неща: конфигурация, обработка на грешки
    │   ├── workspace/     пространства, членове, роли
    │   ├── machine/       регистрация на машини и ресурси
    │   ├── project/       проекти, snapshots, файлове, sync правила
    │   ├── run/           задачи (run), стъпки, зависимости, одобрение
    │   ├── scheduling/    избор на машина: domain, policy (SchedulingPolicy и трите стратегии), service
    │   └── execution/     опити, опашка, StepExecutor, резултати
    ├── main/resources
    │   ├── application.yml
    │   └── db/migration/V1__initial_schema.sql   схемата от Фаза 1
    └── test/java/bg/tues/offload                  тестове
```

Кодът е подреден **по функционалност** (package-by-feature). Нова функционалност е нов пакет, а съществуващите растат независимо. Когато в даден пакет се появят класове, той се разделя така:

- `domain` — JPA entities, value objects, enums и бизнес правилата;
- `repository` — Spring Data JPA repositories;
- `service` — use cases и транзакции;
- `web` — REST controllers и DTO-та с `@Valid` валидация.

Посоката на зависимостите е `web → service → repository/domain`. Споделеното отива в `common`.

## Работа с базата

- **Схемата се променя само с Flyway миграции.** Нов файл `V2__описание.sql`, `V3__...` и т.н. Приложена миграция не се редактира.
- Hibernate е на `ddl-auto: validate`: само проверява, че entity класовете съвпадат със схемата, и никога не я променя.
