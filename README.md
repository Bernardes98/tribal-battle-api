# Tribal Battle API

Backend em Spring Boot 4.1 / Java 17, com Gradle, PostgreSQL em Docker e Liquibase.

## Stack

- Java 17
- Spring Boot 4.1.0
- Gradle
- Spring MVC
- Spring Data JPA
- PostgreSQL 17
- Liquibase
- Lombok

## 1. Gerar o Gradle Wrapper

O projeto inclui `setup-gradle-wrapper.ps1` para gerar o wrapper usando Gradle 9.1.0.
Essa versão pode iniciar com Java 25 e o projeto continua compilando com toolchain Java 17.

No PowerShell, na raiz do projeto:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\setup-gradle-wrapper.ps1
```

Depois disso use sempre o wrapper:

```powershell
.\gradlew.bat clean build
```

## 2. Subir o PostgreSQL

O banco do Docker usa a porta `5433` no Windows para não conflitar com um PostgreSQL local em `5432`.

```powershell
docker compose up -d
docker compose ps
```

Configuração padrão:

- host: `localhost`
- port: `5433`
- database: `tribal_battle`
- username: `tribal_battle`
- password: `tribal_battle`

## 3. Executar a aplicação

```powershell
.\gradlew.bat bootRun
```

API:

```text
http://localhost:8080
```

## 4. Liquibase

O Hibernate está configurado com:

```text
ddl-auto: validate
```

Quem cria e altera o schema é o Liquibase.

Changelog principal:

```text
src/main/resources/db/changelog/db.changelog-master.yaml
```

Primeira migration:

```text
src/main/resources/db/changelog/changes/001-create-shared-simulation.yaml
```

Na primeira execução serão criadas as tabelas:

- `shared_simulation`
- `databasechangelog`
- `databasechangeloglock`

## 5. Acessar o PostgreSQL do container

```powershell
docker exec -it tribal-battle-postgres psql -U tribal_battle -d tribal_battle
```

No `psql`:

```sql
\dt
SELECT * FROM databasechangelog;
SELECT * FROM shared_simulation;
```

## 6. Variáveis de ambiente opcionais

A aplicação aceita:

- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`
- `PORT`
- `FRONTEND_ORIGIN`

Sem variáveis definidas, usa os valores locais do `compose.yaml`.

## 7. Jogo (núcleo da aldeia)

Módulo `game` com mundos, jogadores e aldeias. O tempo é calculado sob demanda:
cada leitura ou ação na aldeia aplica produção, construções e recrutamentos concluídos
até o instante atual (`VillageEngine.synchronize`).

Um mundo padrão (`mundo-1`) é criado na inicialização. Configurável por
`app.game.default-world.{slug,name,size,speed,unit-speed}`.

Endpoints (Bearer token), prefixo `/api/v1/game`:

- `GET /config` – definições de edifícios e unidades
- `GET /worlds` – mundos
- `POST /worlds/{worldId}/join` – entra no mundo e recebe a aldeia inicial
- `GET /worlds/{worldId}/me` – jogador e suas aldeias
- `GET /villages/{id}` – estado da aldeia
- `PATCH /villages/{id}` – renomear
- `POST /villages/{id}/build` / `DELETE /villages/{id}/build/{orderId}`
- `POST /villages/{id}/recruit` / `DELETE /villages/{id}/recruit/{orderId}`

Regras de balanceamento: `game/rules` (`BuildingType`, `UnitType`, `GameFormulas`).

## 8. Mapa e combate

- Cada jogador novo traz 3 aldeias bárbaras para perto (alvos de saque).
- Comandos (`ATTACK`, `SUPPORT`, `RETURN`) viajam na velocidade da unidade mais lenta
  (`minutesPerField * distância / unitSpeed`). Podem ser cancelados nos primeiros 10 minutos.
- `CommandProcessor` resolve os comandos que chegaram, em ordem de chegada, antes de
  cada ação e também a cada segundo (`CommandScheduler`, desligável com
  `app.game.scheduler.enabled=false`). Implantação de instância única: o processamento
  é serializado por um lock na JVM.
- Batalha (`CombatResolver`): fase de batedores, ataque de infantaria/cavalaria contra a
  defesa correspondente, bônus da Paliçada, sorte de ±15%, perdas `(perdedor/vencedor)^1.5`.
  Aríetes derrubam a Paliçada, trabucos danificam o edifício escolhido, sobreviventes
  saqueiam (respeitando o Esconderijo) e voltam com o saque.
- Apoio fica estacionado na aldeia aliada e defende junto; pode ser retirado pelo dono
  ou mandado de volta pelo anfitrião.

Endpoints novos (prefixo `/api/v1/game`):

- `GET /worlds/{worldId}/map?x=&y=&radius=`
- `GET /villages/{id}/movements`
- `POST /villages/{id}/commands/preview?targetVillageId=` (corpo: unidades)
- `POST /villages/{id}/commands` / `POST /villages/{id}/commands/{commandId}/cancel`
- `POST /villages/{id}/supports/{supportId}/return`
- `GET /worlds/{worldId}/reports`, `GET /reports/{id}`, `DELETE /reports/{id}`
