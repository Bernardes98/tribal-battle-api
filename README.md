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

## 9. Conquista e tribos

- **Conquista:** o Paço Real (requer Salão do Clã 15, Quartel 10, Mercado 5) recruta
  Emissários. Cada Emissário que sobrevive a um ataque vencido tira 20–35 de lealdade
  (alcance máximo de 70 campos). Com lealdade ≤ 0 a aldeia muda de dono, fica com 25 de
  lealdade, perde as filas e um Emissário fica nela. A lealdade regenera 1/h (× velocidade).
  Quem perde todas as aldeias pode recomeçar no mesmo mundo (`POST /worlds/{id}/join`).
- **Tribos:** fundar, convidar por nome, aceitar/recusar, cargos (Fundador, Líder, Membro),
  transferência de fundador, expulsão, sair (o fundador passa a tribo adiante; o último
  dissolve), diplomacia unilateral (Aliado, Pacto, Inimigo). O mapa traz a sigla da tribo e a
  relação de cada aldeia vista pela tribo do jogador.
- **Ranking e perfis:** pontos ficam gravados na aldeia; `VillageSettler` aplica a cada 15 s
  as construções concluídas de aldeias que ninguém abriu, para o mapa e o ranking não ficarem
  defasados.

Endpoints novos (prefixo `/api/v1/game`): `GET /worlds/{id}/tribe`, `POST /worlds/{id}/tribes`,
`GET|PATCH|DELETE /tribes/{id}`, `POST /tribes/{id}/leave`, `POST /tribes/{id}/invites`,
`POST /invites/{id}/accept`, `DELETE /invites/{id}`, `PUT /tribes/{id}/members/{playerId}/role`,
`DELETE /tribes/{id}/members/{playerId}`, `PUT /tribes/{id}/relations/{otherId}`,
`GET /worlds/{id}/ranking`, `GET /players/{id}`.
