# OffLoad Backend

Spring Boot услуга с бизнес логиката на OffLoad (ПБО, Фаза 2).

| Компонент | Версия |
|---|---|
| Java | 21 (компилира се с `release 21`) |
| Spring Boot | 4.2.1 (Spring Web MVC, Spring Data JPA, Validation, Actuator) |
| База данни | PostgreSQL 18 (локално през Docker Compose) |
| Миграции | Flyway (`src/main/resources/db/migration`) |
| Build | Maven през wrapper-а `./mvnw` (не е нужно Maven да е инсталиран) |
| Документация на API | OpenAPI + Swagger UI (springdoc) |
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

Интерактивната документация на всички заявки е на http://localhost:8080/swagger-ui.html.

### Изпълнител (worker)

Изпълнителят е същият jar, пуснат с думата `worker`. Той отчита ресурсите на машината, взима одобрените за нея стъпки, изпълнява ги и връща резултата. Няма нужда от база данни.

```bash
./mvnw package -DskipTests
java -jar target/offload-backend-*.jar worker --workspace=1 --actor=boyan --name=laptop
```

На друг компютър машината се представя със свой ключ (решение 49). Създай го с `POST .../machines/{name}/key`, запиши го там във файл и пусни:

```bash
java -jar offload-backend.jar worker --key-file=machine.key
```

| Настройка | Значение |
|---|---|
| `--key-file` | Файл с ключа. Заменя `--workspace`, `--actor` и `--name`. Адресът по подразбиране става `http://localhost:8081`, където стига тунелът от другата машина |
| `--workspace`, `--actor` | Задължителни без ключ: в кое пространство и от чие име. Първата регистрация на машина изисква owner или admin |
| `--server` | Адрес на координатора, по подразбиране `http://localhost:8080` |
| `--name` | Име на машината, по подразбиране името на компютъра |
| `--data` | Папка за кеш и работа, по подразбиране `~/.offload/worker` |
| `--environments=cuda12,d4` | Допълнителни среди. `python3`, `java`, `node`, `docker` и други се откриват сами |
| `--profiles=a,b` | Изпълнява само тези профили |
| `--agent="claude -p"` | Команда за AI стъпки. Без нея те се отказват |

Правила:

- Програмата работи в нова папка с файловете на версията. Резултатите от предишните стъпки са в `inputs/<номер>/<име>`.
- Всичко отпечатано се връща като `log.txt`. Ако обещан изход липсва, стъпката е провалена.
- При изгубена връзка работата продължава, а резултатът се предава, когато координаторът се върне.
- При рестарт на изпълнителя прекъснатата стъпка се отчита като провалена и не се пуска сама втори път.
- **Процесът има правата на потребителя, който е пуснал изпълнителя (решение 45).** Одобрявай само планове, на които вярваш.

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
| `OFFLOAD_BIND` | `127.0.0.1`. Не го отваряй към мрежа, докато хората нямат вход (решение 46) |
| `OFFLOAD_MACHINE_PORT` | `8082`, само за машини с ключ (решение 49) |
| `OFFLOAD_STORAGE` | `data/objects` (съдържанието на файловете) |
| `OFFLOAD_LEASE` | `60s` (след колко време мълчание стъпката се показва като `CONNECTION_LOST`) |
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
| `POST`, `DELETE /api/workspaces/{ws}/machines/{name}/key` | Нов ключ за машината (показва се веднъж) или край на достъпа ѝ. Непозната машина се създава | owner, admin |
| `GET /api/workspaces/{ws}/machines`, `.../machines/{name}` | Машините и последно отчетените им ресурси | член |
| `PUT /api/workspaces/{ws}/machines/{name}/resources` | Heartbeat: текущите свободни ресурси, `lastSeen` става „сега“ | член (опростяване до идентичност на машините) |
| `POST .../machines/{name}/disable`, `.../enable` | Изключва машината от разпределението или я връща | owner, admin |
| `GET .../machines/{name}/availability?cpu=&ramMib=&vramMib=&env=` | Може ли машината да поеме стъпка с тези изисквания сега и ако не, защо | член |
| `POST /api/workspaces/{ws}/projects` | Създава проект (`id` като `vision`, `name`) | owner, admin |
| `GET /api/workspaces/{ws}/projects`, `.../projects/{id}` | Проектите | член |
| `POST /api/workspaces/{ws}/objects` | Регистрира съдържание на файл (`sha` = SHA-256, `byteCount`, `locator`). Повторение със същия размер връща 200, с различен 409 | член |
| `PUT .../objects/{sha}/content`, `GET .../objects/{sha}/content` | Качва и сваля съдържание. Хешът се проверява при качване | член |
| `POST .../objects/missing` | От списък с хешове връща тези, чието съдържание още липсва | член |
| `POST .../projects/{id}/snapshots` | Неизменима версия (`id` като `S17`, `files[{path, sha}]`). Пътищата са относителни, без `..`. Всеки `sha` трябва да е регистриран, иначе 422 | член |
| `GET .../projects/{id}/snapshots`, `.../snapshots/{sid}` | Версиите (най-новата първа) и файловете на една версия | член |
| `POST /api/workspaces/{ws}/runs` | Предлага задача: `projectId`, `snapshotId`, `requestKey` (UUID), `goal`, `resultMode` (`ARTIFACTS`/`PATCH`/`APPLY`), `steps[{seq, kind, machine, requires[], spec}]`, `policy` (`ESTIMATED_TIME` по подразбиране или `RESOURCE_BASED`). `machine` е по избор. Отговорът 201 съдържа `placements`: коя машина и защо. Повторение със същия ключ връща 200 (решение 38) | член |
| `GET /api/workspaces/{ws}/runs`, `.../runs/{id}` | Задачите (най-новата първа) и една задача със стъпките ѝ | операторът своите, owner/admin всички (решение 37) |
| `POST .../runs/{id}/approve` | Одобрява задачата. Само след това стъпките могат да започнат (trigger `check_dispatch`) | заявителят, owner, admin |
| `POST .../runs/{id}/cancel` | Иска спиране. Чакащите стъпки отпадат веднага, работещата след потвърждение от машината | заявителят, owner, admin |
| `POST .../runs/{id}/retry` | Разрешава нов опит за провалените стъпки | заявителят, owner, admin |
| `POST .../runs/{id}/steps/{seq}/confirm-stopped` | Човек потвърждава, че процесът на замлъкнала машина е спрял | заявителят, owner, admin |
| `POST .../machines/{name}/claim` | Машината взима следващата си стъпка (`claimKey`). 204, ако няма | член (изпълнителят) |
| `POST .../runs/{id}/steps/{seq}/attempts/{no}/renew`, `.../complete` | „Още работя“ и предаване на резултата | държателят на `claimKey` |

Графът на задачата е валиден, когато номерата на стъпките са уникални и всяка зависимост сочи към съществуваща **по-ранна** стъпка. Така цикъл е невъзможен (същото правило като `CHECK (requires_seq < seq)` в схемата). Всички грешки в графа се връщат наведнъж в `detail`.

### Състояния (решения 42–44)

Състоянията се извеждат от одобрението, отмяната и опитите при всяко четене. Не се записват отделно.

| Стъпка | Значение |
|---|---|
| `PROPOSED` | Чака одобрение от човек |
| `WAITING` | Чака резултат от по-ранна стъпка |
| `QUEUED` | Готова е и чака машината. `stepsAhead` е мястото в опашката |
| `RUNNING` | Машината работи и се обажда |
| `CONNECTION_LOST` | Машината мълчи. Програмата може още да работи |
| `SUCCEEDED`, `FAILED`, `CANCELLED` | Край |
| `BLOCKED` | По-ранна стъпка се е провалила |

Задачата е `PROPOSED`, `QUEUED`, `RUNNING`, `CANCELLING`, `COMPLETED`, `FAILED` или `CANCELLED`. `safeToDisconnect` показва дали подаващият лаптоп може да се изключи.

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
    │   ├── execution/     взимане на стъпка, подновяване, предаване; executor/ = StepExecutor (процес, AI агент)
    │   └── worker/        програмата на всяка машина (чиста Java, без Spring)
    ├── main/resources
    │   ├── application.yml
    │   └── db/migration/V1 = схемата от Фаза 1, V2 = изпълнение, V3 = ключове
    └── test/java/bg/tues/offload                  тестове
```

Кодът е подреден **по функционалност** (package-by-feature). Нова функционалност е нов пакет, а съществуващите растат независимо. Когато в даден пакет се появят класове, той се разделя така:

- `domain` — JPA entities, value objects, enums и бизнес правилата;
- `repository` — Spring Data JPA repositories;
- `service` — use cases и транзакции;
- `web` — REST controllers и DTO-та с `@Valid` валидация.

Посоката на зависимостите е `web → service → repository/domain`. Споделеното отива в `common`.

## Работа с базата

- **Схемата се променя само с Flyway миграции.** Нов файл `V4__описание.sql` и т.н. Приложена миграция не се редактира.
- Hibernate е на `ddl-auto: validate`: само проверява, че entity класовете съвпадат със схемата, и никога не я променя.
