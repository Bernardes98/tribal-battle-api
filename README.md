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
- `GAME_CLOCK_OFFSET`: adianta o relógio do jogo para testes locais (ex.: `PT14H` para jogar no
  período noturno durante o dia). Deixe vazio em produção.
- `DOMINATION_SHARE`, `DOMINATION_HOLD`, `DOMINATION_MIN_VILLAGES`: regra do fim de mundo
  (padrão `0.6`, `P7D` e `50`).
- `BEGINNER_PROTECTION`: duração da proteção de iniciante na velocidade 1 (padrão `P3D`; `PT0S`
  desliga).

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

## 10. Mercado e mensagens

- **Mercado:** cada nível dá mercadores (`round(2 × 1,15^(nível−1))`); cada um carrega
  1.000 recursos e anda 6 min/campo (÷ velocidade das unidades). Ao chegar, a carga entra no
  armazém do destino (até a capacidade) e os mercadores voltam vazios no mesmo tempo. Só se
  envia para aldeias de jogadores. Entregas e ataques são resolvidos na ordem de chegada.
- **Ofertas:** proporção entre 1:2 e 2:1, até 10 por aldeia. Os recursos oferecidos e os
  mercadores ficam reservados; retirar a oferta devolve os recursos. Quem aceita paga o recurso
  pedido e os dois lados enviam mercadores ao mesmo tempo. Relatórios `TRADE_RECEIVED` e
  `RESOURCES_RECEIVED` avisam quem recebe de outro jogador.
- **Mensagens:** conversas com até 20 destinatários (por nome), resposta, marcação de lidas e
  arquivamento (a conversa volta se alguém responder).
- **Fórum da tribo:** tópicos e respostas só para membros; o autor ou a liderança apaga um
  tópico; dissolver a tribo apaga o fórum.

Endpoints novos (prefixo `/api/v1/game`): `GET /villages/{id}/market`,
`GET /villages/{id}/market/preview?targetVillageId=`, `POST /villages/{id}/market/transports`,
`GET|POST /villages/{id}/market/offers`, `DELETE /villages/{id}/market/offers/{offerId}`,
`POST /villages/{id}/market/offers/{offerId}/accept`, `GET /worlds/{id}/unread`,
`GET|POST /worlds/{id}/messages`, `GET|DELETE /messages/{id}`, `POST /messages/{id}/replies`,
`GET|POST /tribes/{id}/forum`, `GET|DELETE /forum/{id}`, `POST /forum/{id}/posts`.

## 11. Eventos e conquistas

- **Feitos:** cada batalha soma, na semana em que aconteceu (segunda a domingo, UTC), os pontos
  de atacante (população inimiga derrotada atacando), de defensor (população atacante derrotada
  nas suas aldeias), o saque e as conquistas. Tabela `game_player_feat`.
- **Ranking de feitos:** atacante, defensor, saqueador e conquistador, por jogador e por tribo
  (membros atuais), da semana ou de todo o mundo. Mostra os 20 primeiros e a posição do jogador.
- **Medalhas:** 12 medalhas definidas em `Achievement` (primeiro saque, senhor da guerra,
  muralha viva, conquistador, império, mestre de obras...). São conferidas quando o jogador
  consulta o progresso; as novas ficam marcadas até serem vistas.
- **Missões de início:** 13 missões em `Quest` (evoluir Serraria, Pedreira e Mina, construir o
  Quartel, recrutar lanceiros, primeiro saque, entrar numa tribo...). Concluída, a recompensa é
  resgatada uma vez, na aldeia escolhida, até a capacidade do armazém.
- **Eventos do mundo:** calendário fixo contado da criação do mundo, em ciclos de 48 h: 24 h de
  evento e 24 h de pausa, revezando **Lua de Saque** (+50% de saque), **Festa dos Pedreiros**
  (construções 25% mais rápidas) e **Tambores de Guerra** (recrutamento 25% mais rápido). O efeito
  vale no momento da ordem (construção, recrutamento) ou da batalha (saque). A produção não muda.

Endpoints novos (prefixo `/api/v1/game`): `GET /worlds/{id}/events`, `GET /worlds/{id}/progress`,
`GET /worlds/{id}/achievements`, `POST /worlds/{id}/achievements/seen`,
`GET /players/{id}/medals`, `GET /worlds/{id}/quests`,
`POST /villages/{id}/quests/{code}/claim`, `GET /worlds/{id}/rankings/feats?period=WEEK|ALL`.

## 12. Pesquisa e moedas

- **Forja** (novo edifício, requer Salão do Clã 5 e Quartel 1): toda tropa além do Lanceiro (e do
  Emissário) precisa ser pesquisada antes de recrutar. Cada pesquisa pede um nível mínimo da Forja
  (Espadachim, Saqueador e Batedor no 1; Arqueiro no 3; Cavaleiro e Aríete no 5; Trabuco no 10;
  Guardião Montado no 12). Aldeias que já tinham essas tropas recebem a pesquisa pela migração 019.
- **Melhorias de combate:** *Lâminas Temperadas* (+5% de ataque das tropas que partem da aldeia,
  por nível) e *Escudos Reforçados* (+5% de defesa de todas as tropas que defendem a aldeia), 5
  níveis cada, aplicados em `CombatResolver`.
- **Pesquisas da aldeia** (no Salão do Clã): árvore com *Rotação de Culturas* (+10% de produção) →
  *Celeiros Selados* (+15% de armazém) e *Estradas de Pedra* (marcha 8% mais rápida) → *Guilda dos
  Mestres* (obras 6% mais rápidas). 3 níveis cada, com custo e tempo crescentes.
- A Forja e o Salão pesquisam ao mesmo tempo, uma pesquisa por vez em cada. Cancelar devolve todo
  o custo. Pesquisas são permanentes e valem só para a aldeia (tabelas `game_village_research` e
  `game_research_order`); terminam no momento certo da simulação, como as construções.
- **Moedas de ouro:** o Paço Real cunha moedas (12.000 madeira, 14.000 pedra e 11.000 ferro cada).
  O Emissário custa 8.000/9.000/7.000 e mais moedas: `1 + emissários que você tem (vivos, em
  treino, marchando ou apoiando) + aldeias além da primeira`. Cancelar o treino devolve as moedas
  das unidades não formadas.
- **Moedas no mercado:** mercadores levam moedas entre as aldeias do mesmo jogador (cada moeda
  ocupa um mercador), para juntar o ouro na aldeia que vai formar os Emissários.

Endpoints novos (prefixo `/api/v1/game`): `GET|POST /villages/{id}/research`,
`DELETE /villages/{id}/research/{orderId}`, `GET /villages/{id}/court`,
`POST /villages/{id}/court/mint`. `POST /villages/{id}/market/transports` aceita `coins`; a aldeia
traz `coins` e as opções de recrutamento trazem `researched` e `coinCost`.

## 13. Herói e itens

Sistema simples, de um Herói por jogador, sem níveis nem habilidades:

- **Santuário** (novo edifício, nível único, requer Salão do Clã 3): convoca o **Herói**
  (400/400/400, 1 de população, 1 h de treino). Só existe um Herói por jogador, contando os que
  estão em casa, em treino, marchando ou apoiando (`HERO_EXISTS`). Ele luta como uma tropa comum
  (ataque 150, defesa 250/400) e pode morrer; aí é só convocar outro.
- **Itens:** 8 itens em `HeroItem`, cada um ligado a uma tropa: Lança de Freixo (Lanceiro), Espada
  Rúnica (Espadachim), Machado do Saqueador (Saqueador), Arco do Falcão (Arqueiro), Estandarte de
  Guerra (Cavaleiro), Elmo do Guardião (Guardião Montado) com +10% a +30% de ataque e defesa;
  Martelo de Cerco (Aríetes com o dobro de dano na Paliçada) e Mira de Bronze (Trabucos com o dobro
  de dano nos edifícios).
- **Encontrar itens:** quando o Herói ataca, vence e sobrevive, a primeira vitória sempre traz um
  item; as seguintes têm 20% de chance. Não há repetidos. Os itens ficam com o jogador
  (`game_player_item`) mesmo se o Herói cair.
- **Equipar:** um item por vez (`game_player.hero_item`), trocado só com o Herói em uma aldeia
  (`HERO_AWAY`). O item vale na batalha em que o Herói está: no ataque para as tropas que vão com
  ele; na defesa para as tropas da aldeia onde ele está (em casa ou apoiando).
- Relatórios de batalha trazem `attackerItem`, `defenderItems` e `itemFound`.
- Nova missão de início: "Um campeão para o clã" (construir o Santuário e convocar o Herói).

Endpoints novos (prefixo `/api/v1/game`): `GET /worlds/{id}/hero` e
`POST /worlds/{id}/hero/equip` (`{"item": "ASH_SPEAR"}`, ou `null` para guardar o item).

## 14. Noite e moral

Duas regras simples que protegem quem defende (`NightAndMorale`):

- **Período noturno:** das 0h às 8h, horário de Brasília, a defesa das aldeias de jogadores vale
  **2×** (tropas, Paliçada e defesa base). Vale a hora em que o ataque **chega**. Aldeias bárbaras
  não têm bônus noturno.
- **Moral:** atacar um jogador bem menor enfraquece o ataque:
  `moral = mín(100%, 30% + 3 × pontos do defensor / pontos do atacante)`. Fica em 100% enquanto o
  defensor tiver ao menos cerca de 1/4 dos pontos do atacante, e nunca cai abaixo de 30%. Contra
  bárbaras a moral é sempre 100%. Usa os pontos de todas as aldeias dos dois jogadores no momento da
  chegada.
- A prévia do ataque (`POST /villages/{id}/commands/preview`) traz `morale` e `nightArrival`; o
  relatório de batalha traz `morale` e `night`; `GET /config` traz `night` (fuso, horas, fator de
  defesa e moral mínima).

## 15. Ajustes de equilíbrio: proteção de iniciante

- Todo jogador que entra no mundo (ou recomeça depois de perder todas as aldeias) fica **3 dias**
  protegido, divididos pela velocidade do mundo (`game_player.protected_until`, migração 021).
- Ninguém pode atacar um jogador protegido (`TARGET_PROTECTED`, 409). Apoio e comércio continuam
  liberados.
- O jogador protegido pode saquear aldeias bárbaras à vontade. Se atacar outro jogador, a proteção
  acaba na hora, para sempre.
- A aldeia (`GET /villages/{id}`) traz `protectedUntil` do dono, e o mapa traz `protectedUntil` de
  cada aldeia de jogador protegido.

## 16. Fim de mundo

- **Vitória por domínio:** vence a tribo que tiver **60%** das aldeias de jogadores (e pelo menos
  50 aldeias) e mantiver isso por **7 dias** sem interrupção, divididos pela velocidade do mundo.
  Aldeias bárbaras não contam. Se cair abaixo da meta, a contagem recomeça.
- O domínio é conferido a cada minuto pelo agendador e sempre que alguém consulta
  `GET /worlds/{id}/domination` (cinco maiores tribos, líder, `endsAt`, vencedor e membros).
- **Mundo encerrado** (`game_world.ended_at`, migração 022): continua visível, mas construir,
  recrutar, atacar, comerciar, pesquisar, cunhar moedas e entrar no mundo respondem
  `WORLD_ENDED` (409). Cancelar ordens e ler continuam liberados. A lista de mundos traz
  `endedAt` e `winnerTribeTag`.

## 17. Hospital e feridos

- Novo edifício **Casa de Cura** (`HOSPITAL`, requer Salão do Clã 5 e Quartel 1): **150 leitos por
  nível**. Os leitos ocupados contam na população.
- Depois de cada batalha, **20%** das tropas perdidas de cada lado vão para a Casa de Cura da aldeia
  de origem, enquanto houver leitos livres. Herói e Emissário nunca voltam feridos. Apoio ferido vai
  para a Casa de Cura da aldeia que mandou o apoio.
- Os feridos se curam em **3 horas**, divididas pela velocidade do mundo, e voltam sozinhos às tropas
  da aldeia (`game_village_wounded`, migração 023). Conquistar a aldeia perde os feridos.
- A aldeia (`GET /villages/{id}`) traz `hospital` (nível, leitos, ocupados e grupos com `healsAt`), e
  o relatório de batalha traz `attackerWounded` e `defenderWounded`.

## 18. Assistente de saque

- Cada jogador guarda dois **modelos de tropas** (A e B), sem Herói nem Emissário:
  `PUT /villages/{id}/farm/templates/{A|B}` com o mapa de unidades.
- `GET /villages/{id}/farm` lista as **50 aldeias bárbaras mais próximas** (até 20 campos), com a
  distância, ataques a caminho, o tempo de viagem de cada modelo e o resultado do **último ataque**:
  `CLEAN` (vitória sem perdas), `LOSSES` (vitória com perdas) ou `DEFEAT`, mais o saque e a capacidade.
- `POST /villages/{id}/farm/send` (`targetVillageId`, `slot`) envia o modelo como um ataque comum.
  Erros: `FARM_TEMPLATE_EMPTY`, `FARM_NOT_BARBARIAN`, `FARM_UNIT_NOT_ALLOWED` e os do envio normal.
- O resultado vem de `game_farm_result` (migração 024), gravado a cada ataque a uma aldeia bárbara,
  sem precisar ler os relatórios.

## 19. Torre de Vigia

- Novo edifício **Torre de Vigia** (`WATCHTOWER`, até o nível 20, requer Salão do Clã 5 e Paliçada 1).
  O raio é de **nível + 1 campos** (nível 1: 2 campos; nível 20: 21 campos).
- Os ataques que chegam continuam sem mostrar as tropas. Com a torre, `GET /villages/{id}/movements`
  traz em cada ataque recebido `spottedAt`, o momento em que ele entra no raio (o ataque anda em linha
  reta). A partir daí traz `slowestUnit`, a unidade mais lenta, que é a que define a velocidade. Assim dá
  para saber se vem um aríete ou um emissário.
- Sem torre, `spottedAt` e `slowestUnit` vêm `null`. Não precisa de migração: os edifícios já ficam em
  `game_village_building`.

## 20. Visão geral das aldeias

- `GET /worlds/{id}/overview` traz todas as aldeias do jogador numa resposta, sincronizadas até agora
  (só leitura, como a tela da aldeia). Para cada uma: recursos, produção, armazém, população, lealdade
  e tropas em casa, além das filas de construção, recrutamento e pesquisa. De cada fila vem o item
  atual, quantos vêm depois, quando o atual termina e quando a fila esvazia.
- Também traz os feridos na Casa de Cura, os ataques chegando (com a hora do próximo), os apoios
  chegando e os movimentos que saíram da aldeia.
- Traz ainda os totais do jogador: recursos, produção por hora, tropas e ataques chegando.

## 21. Argila e Fazenda

- Os recursos passam a se chamar **madeira, argila e ferro**. O edifício da argila é o **Poço de
  Argila** (`QUARRY`). A chave na API continua `stone`, para não quebrar clientes nem dados salvos.
- **Moradias** vira **Fazenda** (`HOMESTEAD`). Como antes, é a **única** fonte de população: cada
  edifício e cada tropa ocupa população, e quando a Fazenda enche a mensagem de erro pede "Amplie a
  Fazenda.". A missão do Poço de Argila e a pesquisa de colheita também usam os nomes novos.
- Não precisa de migração: só os textos mudaram.

## 22. Janela de cada edifício

- Cada edifício em `GET /villages/{id}` traz `effects`, a lista de números que ele muda. Cada efeito
  traz `key`, `label`, `current`, `next` e `unit`. `current` é o valor no nível atual. `next` é o
  valor no nível que a próxima evolução alcança, já contando a fila, e vem `null` no nível máximo.
  - Salão do Clã: tempo de construção, em % do tempo base.
  - Serraria, Poço de Argila e Mina: produção base por hora, com a velocidade do mundo.
  - Armazém: capacidade. Fazenda: população máxima. Esconderijo: quanto fica escondido.
  - Quartel, Estrebaria e Engenharia: tempo de recrutamento, em % do nível 1.
  - Paliçada: bônus de defesa e defesa básica.
  - Mercado: mercadores. Casa de Cura: leitos. Torre de Vigia: raio.
  - Forja, Santuário e Paço Real liberam coisas em vez de mudar um número, então vêm sem efeitos.
- `population` agora também traz como a população da Fazenda se divide: `buildings` (edifícios,
  incluindo níveis na fila), `troops` (em casa, fora e em treino) e `wounded` (feridos na Casa de
  Cura).

## 23. Tutorial guiado

- Migração `025-tutorial` cria a coluna `game_player.tutorial_step`. Ela começa em 0 para quem entra
  num mundo. Jogadores que já existiam começam com **10** (tutorial concluído), para o tutorial não
  aparecer em contas antigas.
- `GET /worlds/{id}/me` traz `tutorialStep`.
- `POST /villages/{id}/tutorial` com `{ "step": n }` avança o tutorial até o passo `n` (0 a 9).
  - Voltar ou repetir um passo não muda nada.
  - Passar do passo 4 exige a Serraria evoluída (nível 2 construído ou na fila). Sem isso, a resposta
    é `TUTORIAL_UPGRADE_FIRST`.
- `POST /villages/{id}/tutorial/finish` só funciona no passo 9.
  - Coloca **250 de madeira, argila e ferro** na aldeia, até o limite do Armazém, e encerra o
    tutorial (passo 10).
  - Paga uma única vez: chamar de novo dá `TUTORIAL_FINISHED`.
- `POST /villages/{id}/tutorial/skip` encerra o tutorial sem o presente.
- Os passos, de 0 a 9: boas-vindas, recursos, Fazenda, abrir a Serraria, evoluí-la, fila, abrir o
  mapa, voltar à aldeia, missões e presente.

## 24. Recompensa diária

- Um baú por dia, por jogador e por mundo. O dia vira à meia-noite de Brasília.
- Dias seguidos formam uma semana de baús que vão melhorando. O valor é igual para madeira, argila
  e ferro:

  | Dia | Recursos (cada) | Extra |
  |-----|-----------------|-------|
  | 1 | 300 | |
  | 2 | 500 | |
  | 3 | 700 | |
  | 4 | 900 | |
  | 5 | 1.200 | |
  | 6 | 1.500 | |
  | 7 | 2.000 | 1 moeda de ouro |

- Depois do 7º, a semana recomeça no dia 1. Ficar um dia sem abrir também volta ao dia 1.
- Os recursos vão para a aldeia escolhida, até o limite do Armazém. A moeda vai para a mesma aldeia.
- Migração `026-daily-reward` cria `game_player.daily_streak` e `game_player.daily_claimed_on`.
- `GET /worlds/{id}/daily` devolve:
  - `day`: o baú de hoje (1 a 7);
  - `available`: se ainda dá para abrir hoje;
  - `claimedDays`: quantos baús desta semana já foram abertos;
  - `nextResetAt`: quando começa o próximo dia;
  - `week`: os 7 baús.
- `POST /villages/{id}/daily/claim` abre o baú de hoje e devolve o mesmo estado. Abrir duas vezes no
  mesmo dia dá `DAILY_ALREADY_CLAIMED`.

## 25. Marcadores no mapa

- **Cores.** Cada jogador pode dar uma cor a outro jogador ou a uma tribo inteira.
  - No mapa, a aldeia marcada troca a cor do telhado e ganha uma bandeirinha nessa cor.
  - Se o jogador e a tribo dele estão marcados, vale a cor do jogador.
  - As cores vêm de uma paleta fixa de 10 (`colors` na resposta). Cada jogador pode ter até 100 marcas.
- **Compartilhar com a tribo.** Uma marca com `shared: true` aparece para todos os membros da sua
  tribo, com o nome de quem marcou.
  - Se o membro também marcou o mesmo alvo, vale a marca dele.
  - Quem está fora da tribo não vê nada.
- **Favoritas.** Até 50 aldeias favoritas por jogador, cada uma com uma nota opcional de até 80
  letras. Podem ser bárbaras.
- Migração `027-map-markers` cria `game_map_mark` e `game_map_favorite`. Quando o jogador sai do
  mundo, as duas somem junto. A favorita também some quando a aldeia deixa de existir.
- Endpoints em `/api/v1/game/worlds/{worldId}/markers`. Todos devolvem o estado completo:
  - `GET`: as suas marcas, as que a tribo compartilhou e as favoritas.
  - `PUT /marks` com `{ targetType: PLAYER|TRIBE, targetId, color, shared }`: cria a marca ou troca
    a cor.
  - `DELETE /marks/{targetType}/{targetId}`: apaga uma marca sua.
  - `PUT /favorites/{villageId}` com `{ note }`: favorita a aldeia ou troca a nota.
  - `DELETE /favorites/{villageId}`: tira a aldeia das favoritas.
- Erros:
  - `MARK_BAD_COLOR`: cor fora da paleta.
  - `MARK_BAD_TARGET`: tipo de alvo inválido.
  - `MARK_SELF`: tentou marcar a si mesmo.
  - `MARK_TARGET_NOT_FOUND`: o alvo não existe neste mundo.
  - `MARK_LIMIT` e `FAVORITE_LIMIT`: passou do limite.

## 26. Simulador de batalha

- Usa as mesmas contas das batalhas de verdade (`CombatResolver`). Nada é gravado e nenhuma tropa
  sai da aldeia.
- Cada simulação roda três vezes: com o pior azar (−15%), sem sorte nem azar e com a melhor sorte
  (+15%). Cada resultado traz:
  - vencedor e força de ataque × defesa;
  - perdas e sobreviventes dos dois lados, mais a população perdida;
  - a Paliçada durante e depois da batalha;
  - a carga que os sobreviventes levam;
  - os batedores perdidos.
- `POST /api/v1/game/simulate` recebe:
  - `attackers` e `defenders`, no formato `{ "RAIDER": 100 }`;
  - `wall`, de 0 a 20;
  - `attackResearch` e `defenseResearch`, de 0 a 5 (Lâminas e Escudos da Forja);
  - `morale`, de 30 a 100 (%);
  - `night`, que dobra a defesa;
  - `attackerItem` e `defenderItem`, que só contam se o herói estiver naquele lado.
- `GET /api/v1/game/villages/{id}/simulate/prefill?target={villageId}` devolve um ponto de partida:
  - as suas tropas em casa, o nível de Lâminas e o item do herói, se ele estiver em casa;
  - a moral e a noite de agora;
  - os defensores e a Paliçada do seu último relatório sobre o alvo. Vale relatório de espionagem ou
    de ataque, e conta os defensores que sobraram.
  - `intelAt` diz quando foi esse relatório. Sem relatório, os defensores vêm vazios.
- Erros:
  - `SIM_NO_ATTACKERS`: nenhuma tropa no ataque.
  - `SIM_BAD_UNIT`: tropa desconhecida.
  - `SIM_BAD_AMOUNT`: quantidade inválida.
  - `SIM_BAD_ITEM`: item desconhecido.

## 27. Recrutar em massa

- Uma tela para pôr tropas na fila de várias aldeias de uma vez.
- `GET /api/v1/game/worlds/{worldId}/mass-recruit` devolve todas as suas aldeias, cada uma no mesmo
  formato de `GET /villages/{id}`:
  - recursos;
  - população;
  - opções de recrutamento, com `maxRecruitable`;
  - filas.
- `POST /api/v1/game/worlds/{worldId}/mass-recruit` com
  `{ "orders": [{ "villageId", "unit", "amount" }] }`, até 300 ordens.
  - Cada ordem passa pelo recrutamento normal da aldeia, numa transação própria. Uma ordem que não
    cabe (recursos, Fazenda, edifício, pesquisa) não impede as outras.
  - A resposta traz `queued` (quantas ordens entraram na fila) e `failed` (quantas não entraram).
  - `lines` tem uma linha por ordem: `ok`, ou `code` e `message` com o motivo.
  - `state` traz as aldeias já atualizadas.
  - Uma aldeia que não é sua, ou que é de outro mundo, responde `VILLAGE_NOT_FOUND` só naquela linha.

## 28. Chat da tribo

- Um chat ao vivo só para os membros da tribo, em `/api/v1/game/worlds/{worldId}/tribe-chat`:
  - `GET` devolve as últimas 50 linhas; `?after={id}` devolve só as linhas depois daquela.
    - A resposta também traz a tribo (`tribeId`, `tribeTag`, `tribeName`), `unread` e `readId`
      (a última linha que você viu).
    - Quem não tem tribo recebe `inTribe: false` e nenhuma linha.
  - `GET /unread` devolve só `{ inTribe, unread }`, para o aviso no HUD.
  - `POST` com `{ "body" }` escreve uma linha (201).
  - `POST /read?upTo={id}` marca como lido até aquela linha. A marca nunca volta para trás.
- Regras:
  - Até 500 caracteres. Quebras de linha viram espaço e caracteres de controle são removidos.
  - Uma linha vazia responde `CHAT_EMPTY` (400).
  - Sem tribo responde `CHAT_NO_TRIBE` (409).
  - Uma linha por segundo por jogador; mais rápido responde `CHAT_TOO_FAST` (409).
  - Escrever marca como lido tudo até a sua própria linha.
- O jogo também escreve no chat (linhas de sistema, sem autor):
  - alguém fundou a tribo, entrou, saiu ou foi expulso;
  - o fundador saiu e outro membro passou a liderar;
  - um membro conquistou uma aldeia, ou perdeu uma.
- Não lidas são as linhas de outros membros e as do sistema depois da sua marca. A sua própria linha
  de sistema ("fundou", "entrou") já conta como lida. Quem entra começa do próprio aviso de entrada e
  pode ler o que foi dito antes.
- Quando um jogador sai do mundo, as linhas dele ficam, sem autor. A tribo desfeita apaga o chat.

## 29. Predefinições de tropas

- Conjuntos de tropas com nome ("Saque leve", "Nobre + escolta") que o jogador salva uma vez e usa
  em todas as suas aldeias do mundo, em `/api/v1/game/worlds/{worldId}/presets`:
  - `GET` devolve `{ presets: [{ id, name, units }], max }`, em ordem de nome (sem diferenciar
    acentos e maiúsculas);
  - `POST` com `{ "name", "units": { "RIDER": 20, ... } }` cria uma (201);
  - `PUT /{presetId}` troca o nome e as tropas;
  - `DELETE /{presetId}` apaga.
  - Todas as respostas devolvem a lista atualizada.
- Regras:
  - Nome de 1 a 30 letras; espaços extras são removidos. Senão, `PRESET_BAD_NAME` (400).
  - Nomes não se repetem, sem diferenciar maiúsculas: `PRESET_NAME_TAKEN` (409).
  - Pelo menos uma tropa (`PRESET_EMPTY`), unidades conhecidas (`UNKNOWN_UNIT`) e até 100.000 de
    cada (`COMMAND_INVALID_AMOUNT`). Quantidades 0 são ignoradas. Herói e Emissário podem entrar.
  - Até 20 por jogador: `PRESET_LIMIT` (409).
  - A predefinição de outro jogador responde `PRESET_NOT_FOUND` (404).
- A predefinição só preenche o formulário: o envio continua passando pelas regras normais da Praça.

## 30. Compartilhar relatórios com a tribo

- `POST /api/v1/game/reports/{reportId}/share` com `{ "comment" }` (opcional) publica um dos seus
  relatórios no chat da tribo (201). A resposta é a linha do chat.
  - A tribo guarda uma cópia do relatório. Ela continua abrindo mesmo se o dono apagar o original
    ou sair da tribo.
  - Sem comentário, a linha diz "Compartilhou um relatório.".
  - O mesmo relatório só pode ser compartilhado uma vez por tribo: `REPORT_ALREADY_SHARED` (409).
  - Só relatórios seus: os de outro jogador respondem `REPORT_NOT_FOUND` (404).
  - Sem tribo responde `CHAT_NO_TRIBE` (409). Vale o mesmo limite de uma linha por segundo do chat.
- As linhas do chat trazem `report: { id, kind, title }` quando têm um relatório, ou `null`.
- `GET /api/v1/game/worlds/{worldId}/shared-reports/{id}` abre o relatório compartilhado, no mesmo
  formato de `GET /reports/{id}`, mais `sharedBy` e `sharedAt`.
  - Só membros atuais da tribo: os demais recebem `SHARED_REPORT_NOT_FOUND` (404).
  - A tribo desfeita apaga as cópias.

## 31. Expedições

- Aldeões saem para coletar recursos, uma expedição por vez por jogador. É a versão do jogo para um
  depósito de recursos.
- Sempre há três ofertas: **curta** (30 min), **média** (2 h) e **longa** (6 h).
  - Cada uma vai a um lugar que decide o recurso que mais vem: Bosque dos lenhadores (madeira),
    Pedreira abandonada (argila), Mina esquecida (ferro) ou Caravana de mercadores (equilibrado).
  - O total é 450, 1.500 ou 3.600 recursos, com 90% a 110% de sorte, vezes um multiplicador pelos
    pontos do jogador: 1x no começo, até 9x com 20.000 pontos.
  - As ofertas são fixas para cada jogador e rodada. Coletar avança a rodada e traz três ofertas novas.
- Endpoints:
  - `GET /api/v1/game/worlds/{worldId}/expeditions` devolve `offers` (slot, lugar, duração e recompensa)
    e `active` (a expedição fora, com `endsAt` e `ready`), ou `active: null`.
  - `POST /api/v1/game/worlds/{worldId}/expeditions/{slot}/start` manda a oferta 0, 1 ou 2. A
    recompensa fica fixa na saída.
  - `POST /api/v1/game/villages/{villageId}/expeditions/collect` coleta na aldeia escolhida, até o
    limite do Armazém.
- Erros: `EXPEDITION_BUSY` (já há uma fora), `EXPEDITION_BAD_SLOT`, `EXPEDITION_NONE` (nada para
  coletar), `EXPEDITION_NOT_READY` (ainda não voltou), e `WORLD_ENDED` com o mundo encerrado.

## 32. Ataques à tribo

- `GET /api/v1/game/worlds/{worldId}/tribe-incoming` devolve `{ inTribe, attacks }`: todos os ataques
  a caminho das aldeias dos membros da tribo, do que chega primeiro ao último (até 200).
- Cada ataque vem no mesmo formato dos movimentos da Praça (`CommandResponse`), visto pela aldeia
  atacada:
  - as tropas ficam escondidas (`units: null`);
  - a Torre de Vigia da aldeia atacada revela a unidade mais lenta (`slowestUnit`) quando o ataque
    entra no alcance dela.
- Apoios e retornos não entram. Quem não tem tribo recebe `inTribe: false` e a lista vazia.
- O planejador de chegada da Praça é só do cliente: ele usa a duração da viagem de
  `GET /villages/{id}/commands/preview` para dizer a hora de enviar.

## 33. Histórico do jogador

- A migração `032-points-history` cria `game_player_points_day`: os pontos e o número de aldeias de
  cada jogador em cada dia (UTC). Há uma linha por jogador e dia.
- O agendador grava os pontos de hoje de todos os jogadores dos mundos em andamento.
  - Ele roda a cada 10 minutos (`app.game.scheduler.history-delay-ms`, padrão 600000).
  - A primeira gravação acontece 30 s depois de subir a aplicação.
  - Cada gravação do dia substitui a anterior.
- `GET /api/v1/game/players/{playerId}` ganhou dois campos:
  - `history`: os últimos 30 dias, do mais antigo ao mais novo (`day`, `points`, `villages`).
    O último item é sempre hoje, com os pontos ao vivo.
  - `battle`: os totais do mundo inteiro, somando as semanas de `game_player_feat`:
    - `attack`: população inimiga derrotada atacando;
    - `defense`: atacantes derrotados nas aldeias do jogador;
    - `loot`: recursos saqueados;
    - `conquests`: aldeias conquistadas.

## 34. Grupos de aldeias

- A migração `033-village-groups` cria duas tabelas:
  - `game_village_group`: nome e cor de cada grupo;
  - `game_village_group_village`: as aldeias de cada grupo.
- Os endpoints ficam em `/api/v1/game/worlds/{worldId}/village-groups`:
  - `GET` lista os grupos por nome. Devolve `{ groups, colors, max }`.
  - `POST` cria um grupo com `{ name, color?, villageIds? }` e responde 201.
  - `PUT /{id}` muda só o que vier no corpo. `villageIds`, quando vem, substitui as aldeias do grupo.
  - `DELETE /{id}` apaga o grupo. As aldeias continuam do jogador.
- Regras:
  - no máximo 20 grupos por jogador;
  - nome de 1 a 20 letras, sem repetir (maiúsculas e minúsculas contam como iguais);
  - as cores são as mesmas dos marcadores do mapa;
  - só entram aldeias do próprio jogador.
- Erros: `GROUP_LIMIT`, `GROUP_BAD_NAME`, `GROUP_NAME_TAKEN`, `GROUP_BAD_COLOR`,
  `GROUP_NOT_YOUR_VILLAGE` e `GROUP_NOT_FOUND`.
- Uma aldeia pode estar em vários grupos. Quando o jogador perde a aldeia, ela some dos grupos dele.
  As aldeias saem na ordem em que foram fundadas.

## 35. Relatórios organizados

- A migração `034-report-star` adiciona `starred` em `game_report`.
- `GET /api/v1/game/worlds/{worldId}/reports?filter=` filtra a lista. Os valores são `all` (padrão),
  `unread`, `attack`, `defense`, `support`, `trade` e `starred`:
  - `attack`: ataques, espionagens e conquistas;
  - `defense`: defesas e aldeias perdidas;
  - `support`: apoios;
  - `trade`: trocas e recursos recebidos.
  - Um filtro desconhecido responde `REPORT_BAD_FILTER`.
- Cada relatório da lista e do detalhe traz `starred`.
- `PUT /api/v1/game/reports/{id}/star` com `{ starred }` marca ou desmarca um favorito.
- `POST /api/v1/game/worlds/{worldId}/reports/read-all` marca todos como lidos e devolve `{ changed }`.
- `POST /api/v1/game/worlds/{worldId}/reports/delete` apaga relatórios:
  - com `{ ids: [...] }`, apaga os escolhidos (até 500); ids de outros jogadores são ignorados;
  - com `{ ids: null }`, apaga todos os lidos que não são favoritos.

## 36. Equilibrar recursos

Divide madeira, pedra e ferro entre as aldeias do jogador com um clique, usando os mercadores livres.

- `GET /api/v1/game/worlds/{worldId}/market/balance` mostra o plano sem mudar nada:
  - cada aldeia com armazém, nível do Mercado, mercadores livres, recursos de agora (`before`) e depois da chegada (`after`);
  - a lista de viagens (`trips`) com origem, destino, carga, mercadores e tempo de viagem.
- `POST` no mesmo caminho envia as viagens do plano como transportes normais do Mercado. Sem nada para mover, responde 409 `BALANCE_NOTHING`.
- Como o plano é calculado (`ResourceBalancer`):
  - o alvo de cada recurso é a mesma porcentagem do armazém em todas as aldeias, somando o que já está a caminho;
  - as aldeias com mais sobra enviam primeiro, sempre para os destinos mais próximos;
  - cada mercador leva 1000; a carga é reduzida quando faltam mercadores;
  - viagens com menos de 300 recursos são ignoradas.

## 37. Habilidades da tribo

Os membros doam recursos ao tesouro da tribo; o fundador e os líderes usam o tesouro para subir habilidades que valem para todas as aldeias de todos os membros.

- `GET /api/v1/game/tribes/{tribeId}/skills` (só membros): tesouro, níveis, custo do próximo nível, bônus atual e a lista de quem mais doou.
- `POST /api/v1/game/tribes/{tribeId}/donations` com `{ villageId, wood, stone, iron }`: os recursos saem da aldeia e entram no tesouro. Mínimo de 100 (`TRIBE_DONATION_TOO_SMALL`); sem estoque, `NOT_ENOUGH_RESOURCES`.
- `POST /api/v1/game/tribes/{tribeId}/skills/{skill}/upgrade` (fundador e líderes): gasta o tesouro no próximo nível. Erros: `TRIBE_NOT_LEADER`, `TRIBE_SKILL_UNKNOWN`, `TRIBE_SKILL_MAX`, `TRIBE_TREASURY_LOW`.

| Habilidade | Efeito por nível | Custo do nível n | Máximo |
| --- | --- | --- | --- |
| `HARVEST` Colheita farta | +3% de produção | 20.000 × n | 5 |
| `DEFENSE` Escudos unidos | +2% de defesa das tropas na aldeia | 15.000 × n | 5 |
| `ATTACK` Fúria da tribo | +2% de ataque das tropas enviadas | 15.000 × n | 5 |

- Os níveis ficam copiados em cada aldeia (`tribe_harvest`, `tribe_defense`, `tribe_attack`) e são atualizados quando a habilidade sobe, quando alguém entra, sai ou é expulso, quando a tribo acaba, numa conquista e numa aldeia nova. A produção até esse momento segue a taxa antiga.
- Doações e compras aparecem no chat da tribo.

## 38. Bônus da tribo na aldeia e no simulador

- `GET /api/v1/game/villages/{id}` traz `tribeBonus`: `harvestLevel`, `defenseLevel`, `attackLevel` e os bônus como fração (`harvest`, `defense`, `attack`; 0,06 = +6%). A produção da resposta já inclui a Colheita farta.
- `POST /api/v1/game/simulate` aceita `attackTribe` e `defenseTribe` (0 a 5; ausentes contam como 0), somados à Forja como na batalha de verdade.
- `GET /api/v1/game/villages/{id}/simulate/prefill` traz `attackTribe` (Fúria da tribo da sua tribo) e `defenseTribe` (Escudos unidos da tribo do alvo; 0 para bárbaras).
- O painel de pesquisas mostra só o bônus da Forja; o da tribo aparece à parte.

## 39. Modelos de construção

Um modelo é uma ordem de construção ("Serraria 3, Argila 3, Armazém 6…") que qualquer aldeia do jogador pode seguir sozinha.

- `GET /api/v1/game/worlds/{worldId}/build-templates`: os modelos, os edifícios para o editor e, para cada aldeia, o modelo que segue, o próximo passo, o motivo da espera (`QUEUE_FULL`, `RESOURCES`, `STORAGE`, `POPULATION`, `REQUIREMENTS`) e quantos passos já foram alcançados.
- `POST` no mesmo caminho cria um modelo com `{ name, steps: [{ building, level }] }`; `PUT /{templateId}` altera; `DELETE /{templateId}` apaga e libera as aldeias.
- `PUT /api/v1/game/worlds/{worldId}/build-templates/villages/{villageId}` com `{ templateId }` liga a aldeia ao modelo e já enfileira o que der; `templateId: null` desliga.
- Regras:
  - até 10 modelos por jogador, de 1 a 100 passos, nome de 1 a 30 letras;
  - o próximo passo é o primeiro cujo nível a aldeia ainda não alcançou (fila incluída);
  - se esse passo não puder começar, a aldeia espera; ela não pula para o seguinte, para manter a ordem;
  - a cada 20 s (`app.game.scheduler.template-delay-ms`) o `BuildTemplateRunner` enche a fila das aldeias que seguem um modelo, uma aldeia por transação;
  - uma aldeia conquistada deixa de seguir o modelo do dono anterior.
- Erros: `TEMPLATE_NAME`, `TEMPLATE_STEPS`, `TEMPLATE_STEP_INVALID`, `TEMPLATE_LIMIT`, `TEMPLATE_NOT_FOUND`.

## 40. Modo férias

Para quem vai ficar fora: durante as férias ninguém ataca as aldeias do jogador e ele também não ataca.

- `GET /api/v1/game/worlds/{worldId}/vacation`: `status` (`NONE`, `PENDING` ou `ACTIVE`), `startsAt`, `endsAt`, `availableAt` (quando dá para marcar de novo, ou null), limites e regras.
- `POST` no mesmo caminho com `{ days }` (2 a 14) marca as férias. Elas começam depois de `app.game.vacation.delay` (12 h), para não servirem de fuga de um ataque já à vista.
- `DELETE` cancela férias que ainda não começaram (sem intervalo de espera) ou encerra as férias em andamento na hora.
- Depois das férias (ou da volta antecipada) é preciso esperar `app.game.vacation.cooldown` (7 dias) para marcar outras.
- Enquanto estão valendo:
  - ataques contra o jogador são recusados com `TARGET_ON_VACATION`, e ataques dele com `VACATION_NO_ATTACK` (vale também para o Assistente de saque);
  - ataques enviados antes do começo ainda chegam;
  - apoio, mercado, construção, modelos e recrutamento seguem normalmente;
  - o mapa traz `vacationUntil` em cada aldeia do jogador.
- Erros: `VACATION_DAYS`, `VACATION_ALREADY`, `VACATION_COOLDOWN`, `VACATION_NONE`.

## 41. Missões diárias e semanais

Todo dia há 3 missões do dia e toda semana (a partir de segunda) 3 missões da semana, sorteadas em rodízio entre cinco tipos. Todos os jogadores do mundo recebem as mesmas.

| Tipo | Conta | Dia | Semana |
| --- | --- | --- | --- |
| `BUILD` | níveis colocados na fila (inclusive pelos modelos) | 3 | 30 |
| `RECRUIT` | tropas colocadas na fila (o Herói não conta) | 40 | 500 |
| `WIN` | ataques vencidos | 2 | 20 |
| `LOOT` | recursos saqueados | 1.500 | 25.000 |
| `TRADE` | recursos enviados pelo mercado ou trocados em ofertas | 1.000 | 15.000 |

- `GET /api/v1/game/worlds/{worldId}/missions`: blocos `day` e `week` (`start`, `endsAt`, `missions` com `title`, `target`, `progress`, `completed`, `claimed`, `reward`) e `claimable` (concluídas e ainda não resgatadas).
- `POST /api/v1/game/worlds/{worldId}/missions/claim` com `{ period, metric, villageId }`: paga a recompensa na aldeia escolhida, até o limite do Armazém (como o baú diário). Só vale para missões do período atual; as não resgatadas somem quando ele termina.
- A contagem usa um `UPDATE` atômico na tabela `game_mission_progress` (uma linha por jogador, período e tipo), então ações simultâneas não perdem pontos.
- Erros: `MISSION_VILLAGE`, `MISSION_INVALID`, `MISSION_NOT_FOUND`, `MISSION_NOT_DONE`, `MISSION_ALREADY_CLAIMED`.

## 42. Rotas de comércio

Envios automáticos e repetidos de recursos entre as aldeias do próprio jogador.

- `GET /api/v1/game/worlds/{worldId}/trade-routes`: as rotas do jogador e os limites (`maxRoutes` 20, intervalo de 60 a 1.440 min).
- `POST` no mesmo caminho cria uma rota com `{ originVillageId, targetVillageId, send: {wood, stone, iron}, keep: {wood, stone, iron}, intervalMinutes, active }`. Para mudar ou pausar (`active: false`) uma rota, use `PUT /{routeId}`; para apagar, `DELETE /{routeId}`.
- A cada `app.game.scheduler.trade-route-delay-ms` (30 s), as rotas vencidas enviam mercadores:
  - leva até `send` de cada recurso, sem deixar o estoque da origem abaixo de `keep`;
  - se os mercadores livres não bastarem, a carga é reduzida na mesma proporção;
  - a próxima viagem fica para depois do intervalo. Se nada saiu (`NO_RESOURCES`, `NO_MERCHANTS` ou `NO_MARKET`), a rota tenta de novo em 15 min.
- Cada rota guarda `lastStatus`, `lastRunAt` e `lastSent`. Os envios contam para as missões de mercado.
- Se uma das aldeias muda de dono, a rota é apagada. Ao retomar uma rota pausada, ela roda na hora.
- Erros: `ROUTE_VILLAGES`, `ROUTE_AMOUNT`, `ROUTE_INTERVAL`, `ROUTE_LIMIT`, `ROUTE_NOT_FOUND`.

## 43. Brasão e perfil do jogador

Cada jogador tem um brasão próprio, um lema e um texto "sobre mim".

- O brasão tem forma (`HEATER`, `ROUND`, `KITE`, `BANNER`), cor do campo, divisão (`PLAIN`, `PER_PALE`, `PER_FESS`, `CHEVRON`, `CROSS`, `SALTIRE`, `BEND`, `CHIEF`) com sua cor, e símbolo (`NONE`, `AXE`, `SWORDS`, `TOWER`, `WOLF`, `STAR`, `MOUNTAIN`, `CROWN`, `TREE`, `HORN`) com sua cor. As cores são índices de 0 a 7 de uma paleta que o cliente desenha.
- Quem ainda não escolheu recebe um brasão padrão, sempre o mesmo para o jogador e calculado pelo id. O símbolo sempre contrasta com o campo.
- `GET /api/v1/game/worlds/{worldId}/profile`: o brasão, o lema, o texto e as opções disponíveis.
- `PUT` no mesmo caminho com `{ crest, motto, about }`. Campos nulos ficam como estão, e texto em branco apaga.
  - O lema tem até 60 caracteres e o texto até 500.
  - Caracteres de controle são removidos, menos as quebras de linha.
- O brasão aparece em `GET /players/{id}` (junto com `motto`, `about` e `mine`), no ranking de jogadores e na lista de membros da tribo.
- Guardado em `game_player.crest` (`FORMA:campo:DIVISÃO:cor:SÍMBOLO:cor`), `motto` e `about` (migração 042).
- Erros: `PROFILE_CREST`, `PROFILE_MOTTO`, `PROFILE_ABOUT`, `PROFILE_EMPTY`.

## 44. Conquistas e títulos

As medalhas (seção 11) agora têm nível e cada uma libera um **título** que o jogador mostra ao lado do nome.

- **19 medalhas.** Cada uma é **bronze**, **prata** ou **ouro**. As 7 novas:
  - pontos: 1.000, 10.000 e 50.000;
  - ataque: 10.000 de população derrotada;
  - defesa: 10.000 de população derrotada;
  - 10 aldeias conquistadas;
  - Paliçada no nível 20.
- **Títulos:** cada medalha tem o seu (por exemplo "Raiz Funda", "Terror das Estradas", "Coração de Pedra"). Só dá para usar o título de uma medalha já conquistada.
- `GET /api/v1/game/worlds/{worldId}/achievements` traz `tier` e `title` em cada medalha, e `activeTitle` com o código em uso.
- `PUT /api/v1/game/worlds/{worldId}/achievements/title` com `{ "code": "GROWING" }` escolhe o título; `{ "code": null }` tira.
  - Erros: `TITLE_NOT_FOUND` (404) e `TITLE_LOCKED` (409, medalha ainda não conquistada).
- O título aparece:
  - no perfil (`GET /players/{id}`, campo `title`);
  - no ranking de jogadores;
  - na lista de membros da tribo;
  - nas medalhas do perfil (`GET /players/{id}/medals`, que ganhou `tier` e `title`).
- Guardado em `game_player.title`, com o código da medalha (migração 043).
- Cada medalha nova é gravada numa transação própria. Duas leituras ao mesmo tempo não conflitam mais ao liberar a mesma medalha.

## 45. Relatórios melhores

- **Resultado na lista:** cada item de `GET /worlds/{w}/reports` traz `result`, sempre do ponto de vista de quem lê:
  - `GREEN`: venceu sem perdas;
  - `YELLOW`: venceu com perdas;
  - `RED`: perdeu, ou o ataque perdeu todas as tropas;
  - `null`: o relatório não é de batalha.
- **Saque na lista:** ataques vencidos trazem `loot` (total saqueado) e `lootCapacity` (quanto as tropas podiam carregar).
- **Busca:** `?q=texto` procura no título, sem diferenciar maiúsculas, e combina com `filter`.
  - `%` e `_` contam como texto comum.
  - O limite é de 60 caracteres (erro `REPORT_SEARCH_TOO_LONG`).
- **Navegação:** `GET /reports/{id}` traz `result`, `previousId` (o relatório mais antigo ao lado) e `nextId` (o mais novo), na mesma ordem da lista.
  - A ordem agora é por data e, no empate, por id. Relatórios do mesmo instante não pulam de lugar.

## 46. Configurações e alertas

As preferências de avisos, som e visual agora ficam na conta do jogador e valem em qualquer aparelho.

- `GET /api/v1/game/worlds/{worldId}/settings` devolve:
  - `attacks`, `tribe`, `expedition`, `chat`, `reports`, `builds`: quais avisos aparecem no jogo;
  - `sound`: `OFF`, `ATTACKS` (só ataques) ou `ALL`;
  - `reducedMotion`: animações reduzidas.
- Valores padrão: todos os avisos ligados, menos relatórios e construções. Som desligado e animações normais.
- `PUT` no mesmo caminho muda só os campos enviados. Um `sound` inválido dá erro `SETTINGS_SOUND` (400).
- Guardado em `game_player.settings` como JSON (migração 044). Se o valor guardado não puder ser lido, valem os padrões.
- A permissão de notificação do navegador depende de cada aparelho, por isso fica só no navegador.

## 47. Prêmios semanais dos feitos

Quando a semana termina (segunda-feira, 00:00 UTC), o pódio de cada ranking semanal de feitos (atacante, defensor, saqueador e conquistador) ganha um prêmio.

- **Prêmios:** 1º lugar ganha 4.000, 2º ganha 2.500 e 3º ganha 1.500 de madeira, argila e ferro cada. Também ganham uma taça que aparece no perfil.
- **Quem entra no pódio:** só quem pontuou na categoria. Empates são decididos de forma estável.
- **Entrega:** `WeeklyAwardService.run` roda pelo agendador a cada 5 minutos (`app.game.scheduler.weekly-award-delay-ms`) e entrega a semana anterior uma única vez por mundo. A chave única (mundo, semana, categoria, lugar) impede entrega duplicada.
- `GET /api/v1/game/worlds/{worldId}/weekly-awards` devolve:
  - os prêmios do jogador ainda não resgatados (`pending`);
  - o pódio da última semana entregue (`lastWeek` e `winners`);
  - quando sai o próximo resultado (`nextAwardAt`);
  - o valor de cada lugar (`prizes`).
- `POST /api/v1/game/worlds/{worldId}/weekly-awards/{awardId}/claim` com `{ "villageId": "..." }` resgata o prêmio na aldeia, até o limite do armazém.
  - Erros: `AWARD_NOT_FOUND`, `AWARD_ALREADY_CLAIMED`, `AWARD_VILLAGE`.
- O perfil (`GET /players/{id}`) ganhou `trophies`, a lista de pódios do jogador.
- Guardado na tabela `game_weekly_award` (migração 045).

## 48. Últimas conquistas do mundo

Toda vez que uma aldeia muda de dono, a conquista fica registrada com os nomes e as tribos de cada lado como estavam naquele momento.

- **Registro:** `ConquestRecorder` grava a conquista quando o processador de comandos entrega a aldeia ao atacante. Guarda a aldeia, as coordenadas, os pontos, o novo dono e o antigo, com as tribos. O antigo dono fica vazio quando a aldeia era bárbara.
- `GET /api/v1/game/worlds/{worldId}/conquests?filter=ALL|TRIBE|AGAINST` devolve:
  - as 50 conquistas mais recentes, da mais nova para a mais antiga;
  - `TRIBE` mostra só as conquistas da tribo do jogador, e `AGAINST` só as aldeias que a tribo perdeu. Sem tribo, essas listas vêm vazias e `hasTribe` é `false`;
  - o resumo do mundo (`summary`): jogadores, tribos, aldeias, aldeias bárbaras e conquistas de hoje (dia no fuso do mundo).
  - Erro: `CONQUEST_FILTER` para um filtro desconhecido.
- O perfil (`GET /players/{id}`) ganhou `conquests`: as 10 últimas aldeias que o jogador tomou ou perdeu.
- Guardado na tabela `game_conquest` (migração 046).

## 49. Etiquetas nos ataques recebidos

O defensor pode marcar cada ataque que chega com uma etiqueta curta, como "Emissário", "Fake" ou um texto próprio. A tribo dele vê e pode trocar a mesma etiqueta. O atacante nunca vê.

- `PUT /api/v1/game/commands/{commandId}/label` com `{ "label": "Fake" }` grava a etiqueta, e um texto vazio ou `null` a remove. Responde o ataque atualizado.
  - Pode etiquetar o dono da aldeia atacada e qualquer membro da tribo dele.
  - A etiqueta tem no máximo 30 caracteres. Espaços repetidos viram um só.
  - Erros: `INCOMING_NOT_FOUND` (o ataque não existe, não é um ataque ou não é contra você nem contra a sua tribo) e `LABEL_TOO_LONG`.
- Os ataques recebidos em `GET /villages/{id}/movements` e em `GET /worlds/{id}/tribe-incoming` ganharam `label` e `labelBy` (quem etiquetou). Nos comandos do próprio atacante esses campos ficam vazios.
- Guardado nas colunas `label` e `label_by` de `game_command` (migração 047). A etiqueta some junto com o ataque quando ele chega.

## 50. Circular da tribo e bloqueio de jogadores

**Circular da tribo.** O fundador e os líderes mandam uma mensagem para todos os membros de uma vez.

- `POST /api/v1/game/tribes/{tribeId}/circular` com `{ "subject": "...", "body": "..." }` cria a conversa com todos os membros e responde `201`.
  - A conversa fica marcada com `circular: true` e a sigla da tribo (`tribeTag`), tanto na lista quanto no detalhe.
  - Circulares não aceitam respostas: `canReply` vem `false`, e responder devolve `CIRCULAR_NO_REPLY`.
  - Erros: `TRIBE_NOT_LEADER` (quem não é fundador nem líder), `TRIBE_NOT_MEMBER` e `NO_RECIPIENTS` (nenhum outro membro para receber).
- Membros que bloquearam quem envia não recebem a circular.

**Bloqueio de jogadores.** Cada jogador pode bloquear até 100 outros.

- `GET /api/v1/game/worlds/{worldId}/blocks` lista os bloqueados.
- `POST /api/v1/game/worlds/{worldId}/blocks` com `{ "name": "..." }` bloqueia pelo nome. Bloquear de novo não muda nada.
  - Erros: `PLAYER_NOT_FOUND`, `BLOCK_SELF` e `BLOCK_LIMIT`.
- `DELETE /api/v1/game/worlds/{worldId}/blocks/{playerId}` desbloqueia.
- Efeitos do bloqueio:
  - o bloqueado não consegue abrir conversa com quem o bloqueou (`MESSAGE_BLOCKED`);
  - quem bloqueou também não escreve ao bloqueado enquanto não desbloquear (`MESSAGE_YOU_BLOCKED`);
  - em conversas em grupo antigas, as mensagens do bloqueado ficam fora da lista de quem bloqueou (`hiddenMessages` diz quantas), não marcam a conversa como não lida e não a tiram do arquivo. Ao desbloquear, elas voltam a aparecer.
- O perfil (`GET /players/{id}`) ganhou `blocked`, que diz se você bloqueou aquele jogador.
- Guardado na tabela `game_player_block` e nas colunas `circular` e `tribe_tag` de `game_message_thread` (migração 048).

## 51. Candidaturas para tribos

Além do convite, um jogador sem tribo pode se candidatar a uma tribo que esteja recrutando.

**Para fundador e líderes:**
- `PUT /api/v1/game/tribes/{tribeId}/recruiting` com `{ "recruiting": true, "text": "..." }` abre ou fecha a tribo para candidaturas. O texto, de até 300 caracteres, diz o que a tribo procura.
  - A tribo (`GET /tribes/{id}`) ganhou `recruiting`, `recruitText` e, para os líderes, `pendingApplications`.
- `GET /api/v1/game/tribes/{tribeId}/applications` lista as candidaturas que esperam resposta, com pontos, aldeias e posição de cada jogador no ranking.
- `POST /api/v1/game/applications/{id}/accept` aceita: o jogador entra na tribo, como num convite aceito.
- `POST /api/v1/game/applications/{id}/decline` com `{ "answer": "..." }` recusa, com uma resposta opcional de até 200 caracteres.
- Erros: `TRIBE_NOT_LEADER`, `APPLICATION_NOT_FOUND`, `APPLICATION_DECIDED` (já respondida), `APPLICATION_STALE` (o jogador já entrou em outra tribo) e `TRIBE_FULL`.

**Para quem procura tribo:**
- `GET /api/v1/game/worlds/{worldId}/recruiting` devolve:
  - as tribos que recrutam, com membros, pontos, posição e a sua candidatura aberta a cada uma;
  - as suas 10 últimas candidaturas com o status: `PENDING`, `ACCEPTED`, `DECLINED`, `WITHDRAWN` ou `CLOSED`;
  - para as que já foram respondidas, quem respondeu e a resposta.
- `POST /api/v1/game/tribes/{tribeId}/applications` com `{ "message": "..." }` (até 500 caracteres) envia a candidatura.
  - Cada jogador tem no máximo 3 candidaturas abertas.
  - Erros: `APPLICATION_IN_TRIBE` (você já tem tribo), `TRIBE_NOT_RECRUITING`, `APPLICATION_EXISTS`, `APPLICATION_LIMIT` e `TRIBE_FULL`.
- `DELETE /api/v1/game/applications/{id}` retira a candidatura.
- Ao entrar numa tribo, por candidatura, por convite ou fundando uma, as outras candidaturas abertas viram `CLOSED`.
- Guardado na tabela `game_tribe_application` e nas colunas `recruiting` e `recruit_text` de `game_tribe` (migração 049).

## 52. Histórico da tribo

Cada tribo tem uma linha do tempo com o que aconteceu nela, gravada no momento em que acontece. Cada linha já vem com a frase pronta, em português.

- `GET /api/v1/game/tribes/{tribeId}/history?filter=all|members|war|diplomacy|skills` devolve as 100 linhas mais recentes, da mais nova para a mais antiga.
  - Cada linha tem `kind`, `text`, `at` e, quando faz sentido, `playerId` (para o link do perfil) e `x`/`y` (para o link do mapa).
  - `counts` diz quantas linhas cada filtro tem entre as 100 mais recentes.
  - Só membros da tribo leem o histórico (`TRIBE_NOT_MEMBER`). Filtro desconhecido dá `TRIBE_HISTORY_FILTER`.
- Tipos de linha (`kind`):
  - **Membros:** `FOUNDED` (fundação), `JOINED` (entrou, por convite ou candidatura), `LEFT` (saiu), `KICKED` (expulso, e por quem), `ROLE` (promovido a líder, voltou a membro, fundação passada adiante ou herdada quando o fundador sai) e `RECRUITING` (abriu ou fechou as candidaturas).
  - **Guerra:** `CONQUERED` (um membro tomou uma aldeia) e `LOST` (um membro perdeu uma aldeia). Conquistar a aldeia de alguém da própria tribo gera uma linha só.
  - **Diplomacia:** `RELATION`. Marcar outra tribo como aliada, pacto de não agressão ou inimiga, ou encerrar a relação, escreve uma linha nas duas tribos.
  - **Habilidades:** `SKILL`, quando um líder sobe uma habilidade com o tesouro, com o custo.
- Promoções e rebaixamentos também passam a aparecer no chat da tribo.
- Guardado na tabela `game_tribe_event` (migração 050). Ela é apagada junto com a tribo.

## 53. Continentes e ranking por continente

O mapa é dividido em continentes de 100 × 100 campos. O nome vem da dezena de `y` e da de `x`: **K45** vai de `y` 400 a 499 e de `x` 500 a 599. A regra fica em `rules/Continent`.

- `GET /api/v1/game/worlds/{worldId}/ranking?continent=K45` limita o ranking de jogadores e de tribos às aldeias daquele continente. Os pontos e as aldeias contam só o que está lá.
  - Aceita `K45`, `k45` ou `45`. Qualquer outra coisa dá `CONTINENT_INVALID`.
  - A resposta ganhou `continent` (o filtro usado, ou `null` para o mundo inteiro) e `continents` (os continentes com alguma aldeia de jogador, para o seletor).
- `GET /api/v1/game/worlds/{worldId}/continents` resume cada continente que tem aldeias:
  - `label`, `number`, `minX`, `minY`, total de aldeias, bárbaras, jogadores e pontos;
  - `tribes`: as 3 tribos com mais pontos lá, com aldeias e a porcentagem dos pontos de aldeias de jogadores. A primeira domina o continente;
  - `topPlayer`: o maior jogador do continente;
  - `mine` (você tem aldeia lá) e `myTribeShare` (a parte da sua tribo).
  - `myContinent` é o continente da sua primeira aldeia.

## 54. Pedidos de apoio na tribo

Um membro sob ataque pede à tribo que defenda uma aldeia. A tribo vê os pedidos com os ataques chegando, a defesa que já está lá e o apoio a caminho. O envio do apoio continua sendo feito na hora, pela Praça de Armas.

- `POST /api/v1/game/villages/{villageId}/support-request` com `{ "note": "..." }` (até 200 caracteres) pede apoio para a sua aldeia.
  - Pedir de novo para a mesma aldeia só troca o recado.
  - O chat da tribo recebe a linha "Fulano pede apoio para Aldeia (x|y), com 2 ataques chegando: recado".
  - Cada jogador tem no máximo 5 pedidos abertos (`SUPPORT_REQUEST_LIMIT`). Sem tribo dá `SUPPORT_NO_TRIBE`.
- `GET /api/v1/game/worlds/{worldId}/support-requests` lista os pedidos abertos da sua tribo, o mais urgente primeiro (o próximo ataque a chegar). Cada pedido traz:
  - a aldeia, quem pediu, o recado e quando;
  - `attacks`: os ataques chegando, com atacante, tribo do atacante, origem, hora de chegada e etiqueta. As tropas atacantes continuam escondidas;
  - `defenders`: as tropas que estão na aldeia agora (as do dono e o apoio estacionado) e `stationedSupport`, quantas delas são apoio;
  - `supportComing`: o apoio a caminho, com quem mandou, quantas tropas e a hora de chegada;
  - `mine` e `canClose`.
- `DELETE /api/v1/game/support-requests/{id}` fecha o pedido. Só o dono da aldeia ou um líder pode fechar (`SUPPORT_REQUEST_NOT_YOURS`).
- Os pedidos se fecham sozinhos:
  - `RESOLVED`: 30 minutos depois do último ataque visto chegar, se nada mais estiver vindo (ou 30 minutos depois do pedido, se nunca houve ataque);
  - `STALE`: quando a aldeia muda de dono ou o dono sai da tribo.
- Guardado na tabela `game_support_request` (migração 051).

## 55. Mapa político

- `GET /api/v1/game/worlds/{worldId}/political` devolve tudo o que o mapa político do mundo precisa numa resposta só:
  - `tribes`: as tribos com aldeias, da maior para a menor em pontos, com aldeias, pontos e a relação vista da sua tribo (`MINE`, `ALLY`, `NAP`, `ENEMY` ou `null`);
  - `villages`: cada aldeia de jogador como `{ x, y, tribe }`, em que `tribe` é a posição da tribo na lista, ou `-1` para jogador sem tribo. As aldeias bárbaras ficam de fora.
- As cores das tribos não ficam no servidor. O front calcula cada cor a partir do id da tribo, então ela é a mesma para todos os jogadores.

## 56. Cargos com permissões

- Além de fundador, líder e membro, a tribo tem **cargos**. Cada cargo tem um nome e uma lista de permissões (`rules/TribePermission`):
  - `DESCRIPTION`: editar a descrição;
  - `RECRUIT`: convidar jogadores, retirar convites, abrir ou fechar a tribo e responder candidaturas;
  - `DIPLOMACY`: mudar a diplomacia;
  - `FORUM`: apagar tópicos do fórum de outros membros;
  - `TREASURY`: subir habilidades com o tesouro;
  - `CIRCULAR`: enviar circulares;
  - `SUPPORT`: fechar pedidos de apoio de outros membros.
- O fundador e os líderes continuam podendo tudo. Expulsar membros, mudar o posto (membro/líder/fundador) e dissolver a tribo continuam com eles.
- O componente `TribePermissions` decide o que cada membro pode fazer, e substituiu as checagens de "é líder" em `TribeService`, `TribeApplicationService`, `TribeSkillService`, `MessageService` e `SupportRequestService`. Quando falta permissão, a resposta continua `409 TRIBE_NOT_LEADER`, agora com a mensagem "Seu cargo não permite …".
- `TribeResponse` ganhou `permissions` (o que quem está vendo pode fazer) e cada membro ganhou `cargo` (`{ id, name }` ou `null`). Os convites e o número de candidaturas aparecem para quem tem `RECRUIT`.
- Endpoints (migração `052-tribe-cargos`: tabela `game_tribe_cargo`, colunas `game_tribe.cargos_seeded` e `game_tribe_member.cargo_id`):
  - `GET /api/v1/game/tribes/{tribeId}/cargos`: os cargos com o número de membros, o catálogo de permissões e `canEdit`. Na primeira visita cria os cargos sugeridos: Diplomata, Recrutador, Moderador do fórum e Tesoureiro;
  - `POST /api/v1/game/tribes/{tribeId}/cargos`, `PUT /api/v1/game/cargos/{cargoId}` e `DELETE /api/v1/game/cargos/{cargoId}`: criar, editar e remover cargos (`{ name, permissions }`, até 10 cargos e 30 letras no nome);
  - `PUT /api/v1/game/tribes/{tribeId}/members/{playerId}/cargo` com `{ cargoId }`, ou `null` para tirar o cargo.
- Só o fundador mexe nos cargos (`TRIBE_FOUNDER_ONLY`). Erros: `TRIBE_CARGO_NAME`, `TRIBE_CARGO_EXISTS`, `TRIBE_CARGO_LIMIT`, `TRIBE_CARGO_PERMISSION`, `TRIBE_CARGO_NOT_FOUND`.
- Criar, renomear, mudar ou remover um cargo fica no Histórico da tribo. Dar ou tirar um cargo também aparece no chat da tribo, como "Ana recebeu o cargo Diplomata de Bruno.".
- Teste: `TribeCargoIntegrationTest`.

## 57. Estatísticas do mundo

- `GET /api/v1/game/worlds/{worldId}/stats` (só para jogadores do mundo) devolve:
  - `overview`: nome e idade do mundo, jogadores, tribos com membros, jogadores em tribos, aldeias de jogadores e bárbaras, pontos totais, média de pontos por jogador com aldeia, conquistas nas últimas 24 horas e nos últimos 7 dias;
  - `days`: os últimos 14 dias (a partir do primeiro com dados), com a soma de pontos e aldeias do registro diário de pontos (`game_player_points_day`), quantos jogadores tinham registro e quantas aldeias mudaram de dono;
  - `conquerors`: os 5 jogadores que mais conquistaram em 7 dias, com a tribo atual e os pontos tomados;
  - `tribes`: as 5 tribos que mais ganharam aldeias em 7 dias, com ganhos e perdas. Trocas dentro da mesma tribo não contam;
  - `biggestVillage`: a maior aldeia de jogador, com o dono;
  - `continents`: os 6 continentes com mais aldeias de jogadores, com jogadores e pontos.
- Tudo é calculado na hora, a partir das aldeias, das conquistas e do registro diário de pontos. Não há tabela nova.
- Teste: `WorldStatsIntegrationTest`.

## 58. Brasão da tribo

- A tribo tem brasão, como os jogadores (`game_tribe.crest`, migração `053-tribe-crest`). Enquanto ninguém escolhe um, a tribo recebe um brasão em forma de estandarte calculado a partir do id dela.
- `PUT /api/v1/game/tribes/{tribeId}/crest` com `{ shape, field, pattern, accent, symbol, symbolColor }`, os mesmos valores do brasão do jogador. Pode quem tem a permissão `DESCRIPTION`, que agora se chama "Editar a descrição e o brasão" (fundador, líderes e cargos com ela). Brasão inválido: `400 TRIBE_CREST`.
- O chat da tribo avisa quando o brasão muda.
- O brasão (`crest`) vem em `TribeResponse`, nas tribos do ranking (`TribeRankResponse`) e nas tribos do mapa político (`TribeArea`).
- Teste: `TribeCrestIntegrationTest`.

## 59. Hall da fama

- Quando um mundo termina (a corrida de domínio em `DominationService`), `FameService` guarda uma foto dele em `game_world_fame` (migração `054-world-fame`), como JSON:
  - nome do mundo, início, fim e duração em dias;
  - a tribo vencedora, com brasão e membros;
  - os 5 maiores jogadores e as 5 maiores tribos, com pontos, aldeias e brasões;
  - os 5 maiores atacantes, defensores, saqueadores e conquistadores do mundo inteiro (somando os feitos de guerra de todas as semanas);
  - totais: jogadores, tribos, aldeias e conquistas.
- A foto não muda depois, mesmo que o mundo continue sendo consultado. Mundos que terminaram antes desta versão ganham a foto na primeira visita ao hall.
- `GET /api/v1/game/hall-of-fame` (qualquer usuário logado) devolve todos os mundos encerrados, do mais recente para o mais antigo.
- Teste: `WorldEndIntegrationTest` (o fim do mundo agora também confere o hall da fama).

## 60. Substituto de conta

- Cada jogador pode escolher **um substituto**: um jogador de confiança do mesmo mundo, que joga a conta enquanto o dono está fora. Um mesmo jogador substitui no máximo **2 contas** (`SitterService.MAX_ACCOUNTS`). Tabelas `game_sitter` e `game_sit_log` (migração `055-sitter`).
- Endpoints em `/api/v1/game/worlds/{worldId}`:
  - `GET /sitter`: meu substituto, as contas que eu substituo e as últimas 50 ações do meu substituto;
  - `PUT /sitter {name}`: escolher o substituto. Erros: `SITTER_SELF`, `SITTER_EXISTS` (já existe um; remova antes), `SITTER_LIMIT` (ele já substitui 2 contas), `PLAYER_NOT_FOUND`;
  - `DELETE /sitter`: o dono retoma a conta;
  - `DELETE /sitting/{ownerPlayerId}`: o substituto devolve a conta.
- Para jogar a conta do dono, o cliente manda o cabeçalho `X-Sit-As: <playerId do dono>`. Com ele:
  - `GameAccess.requirePlayer` devolve o jogador do dono, e por isso todas as telas (aldeias, mapa, relatórios, mensagens, tribo…) funcionam como se fosse o dono;
  - `ownVillage` e os relatórios aceitam o substituto ativo.
- Se a substituição acabou, a resposta é `403 SITTING_ENDED`, e o cliente volta para a conta do próprio jogador.
- Decisões da conta ficam só com o dono (`GameAccess.requireNotSitting` → `403 SITTER_FORBIDDEN`): mudar o perfil, marcar ou encerrar férias, sair da tribo, dissolver a tribo. A gestão de substitutos sempre usa a conta do próprio jogador, mesmo com o cabeçalho.
- Cada alteração bem-sucedida feita como substituto fica registrada para o dono em uma frase curta, como "Enviou tropas" ou "Renomeou uma aldeia". Quem grava é `SittingLogInterceptor`, com o texto vindo de `SitActions`. Prévias e simulações não são registradas.
- Teste: `SitterIntegrationTest`.

## 61. Controle de multi contas

- Regra: **uma conta por pessoa em cada mundo**.
- O que é guardado: a cada requisição do jogo, `AccountTraceInterceptor` anota de onde a conta joga, no máximo uma vez a cada 10 minutos por conta, aparelho e rede. Tabela `app_user_trace` (migração `056-account-links`). Duas marcas:
  - o **aparelho**: um id aleatório que o navegador guarda e manda no cabeçalho `X-Device-Id`;
  - a **rede**: o IP do cliente, respeitando `app.http.trust-forwarded-for`.
- Os dois ficam só como hash SHA-256 com sal (`app.multi-account.salt`); o valor original não é guardado. Endereços da própria máquina (127.x, ::1) são ignorados, por isso o jogo local e os testes não ficam ligados entre si.
- Duas contas estão **ligadas** quando:
  - já usaram o mesmo aparelho;
  - usaram a mesma rede nos últimos `app.multi-account.network-days` dias (padrão 7);
  - ou uma é substituta da outra.
- O que muda (`AccountLinks`):
  - entrar num mundo onde outra conta do mesmo aparelho já joga → `409 MULTI_ACCOUNT`, com a dica de usar o substituto de conta;
  - entre contas ligadas, enviar recursos, aceitar oferta do mercado, apoiar ou atacar → `409 MULTI_ACCOUNT_LINKED`.
- A resposta nunca diz qual é a outra conta ligada.
- Teste: `MultiAccountIntegrationTest` (mesmo aparelho, mesma rede, substituto).

## 62. Painel de administração

- Quem administra: as contas cujos e-mails estão em `app.admin.emails` (variável `ADMIN_EMAILS`, separados por vírgula; maiúsculas não importam). `GET /auth/me` devolve `admin: true` para elas.
- Tudo fica em `/api/v1/admin` (`AdminController`, `AdminService`); para as outras contas → `403 ADMIN_ONLY`.
- `GET /overview`: contas, contas suspensas, denúncias abertas e os mundos.
- Contas:
  - `GET /users?q=`: busca por nome ou e-mail, com os jogadores de cada conta;
  - `POST /users/{id}/ban {days, reason}`: suspende por `days` dias, ou bane para sempre com `days` 0 ou vazio. Encerra as sessões da conta. Não vale contra si mesmo nem outro administrador (`ADMIN_BAN_ADMIN`);
  - `DELETE /users/{id}/ban`: levanta a suspensão;
  - conta suspensa: login e qualquer requisição → `403 ACCOUNT_BANNED`, com a data do fim (horário de Brasília) e o motivo. Colunas `app_user.banned_until` e `ban_reason` (migração `057-admin-moderation`).
- Mundos:
  - `POST /worlds {name, speed, unitSpeed, size}` → `201`: abre um mundo novo;
  - `POST /worlds/{id}/end`: encerra o mundo sem vencedor. Ele entra no hall da fama e o jogo fica só para leitura ("Este mundo foi encerrado pela administração.").
- `GET /worlds/{id}/links`: grupos de contas ligadas no mundo, com o motivo ("Mesmo aparelho", "Mesma rede"), a partir dos rastros do controle de multi contas.
- Teste: `AdminModerationIntegrationTest`.

## 63. Denúncias e moderação

- Denunciar: `POST /api/v1/game/worlds/{worldId}/abuse-reports {kind, contentId, reason, details}` → `201`.
  - `kind`: `MESSAGE` (mensagem), `TRIBE_CHAT` (chat da tribo), `FORUM_POST` (fórum da tribo) ou `PROFILE` (perfil);
  - `reason`: `OFFENSE`, `SPAM`, `CHEATING` ou `OTHER`; `details` até 500 caracteres;
  - só denuncia quem pode ver o conteúdo (participante da conversa, membro da tribo, jogador do mesmo mundo). Um substituto não denuncia.
  - Erros: `ABUSE_SELF`, `ABUSE_DUPLICATE` (já há uma denúncia aberta sua sobre aquilo), `404 ABUSE_CONTENT_NOT_FOUND`.
- A denúncia guarda uma cópia do texto na hora (tabela `game_abuse_report`), para o administrador ver mesmo que o autor apague.
- No painel:
  - `GET /admin/reports?status=OPEN|CLOSED`;
  - `POST /admin/reports/{id}/resolve {action, removeContent, banDays, note}`: `RESOLVE` ou `DISMISS`; pode trocar o texto por "[removido pela moderação]" e suspender o autor na mesma ação.
- Filtro de palavras (`WordFilter`, tabela `moderation_word`):
  - `GET`/`PUT /admin/words` edita a lista;
  - cada palavra da lista vira asteriscos, como palavra inteira, sem ligar para maiúsculas nem acentos;
  - vale para mensagens, fórum, chat da tribo, lema e "sobre" do perfil, e descrição da tribo.

## 64. Colocar o jogo online

- Guia passo a passo em português: `DEPLOY.md`.
- `deploy/compose.yaml` sobe tudo num servidor: PostgreSQL, a API (perfil `prod`), as páginas (imagem do repositório `tribal-battle`, construída de `../../tribal-battle`) e o Caddy, que busca o certificado HTTPS sozinho.
- Variáveis em `deploy/.env.example`.
- O IP do jogador chega à API num só valor de `X-Forwarded-For`, definido pelo nginx, que só aceita esse cabeçalho de proxies da rede interna. Assim o limite de cadastros e o controle de multi contas não são enganados por um cabeçalho forjado.
- Integração contínua: `.github/workflows/ci.yml` roda os testes a cada push na `main` e em pull requests.

## 65. Conta mais segura

- **Confirmação de e-mail** (`AccountSecurityService`, tabela `email_verification_token`, migração `058-account-security`):
  - o cadastro envia um link (`/confirmar-email?token=…`, vale 48 horas; só o hash SHA-256 fica guardado);
  - `POST /auth/email/verify {token}` confirma; `POST /auth/email/resend` reenvia, no máximo uma vez por minuto (`429 EMAIL_RESEND_TOO_SOON`);
  - com `app.auth.require-email-verification` (`REQUIRE_EMAIL_VERIFICATION`, padrão `false`), entrar num mundo sem confirmar → `403 EMAIL_NOT_VERIFIED`;
  - contas criadas antes desta versão contam como confirmadas.
- **Verificação em duas etapas** (TOTP, RFC 6238: 6 dígitos a cada 30 segundos, os mesmos do Google Authenticator):
  - `POST /auth/2fa/setup` → chave e link `otpauth://` (o site mostra o QR code);
  - `POST /auth/2fa/enable {code}` liga e devolve 8 **códigos de recuperação** (`XXXX-XXXX`, uso único, guardados como hash na tabela `app_user_recovery_code`);
  - login com a verificação ligada: sem `code` → `401 TWO_FACTOR_REQUIRED`; código errado → `401 TWO_FACTOR_INVALID`. Aceita o código do aplicativo (com um passo de folga para relógio atrasado) ou um código de recuperação;
  - `POST /auth/2fa/disable {password, code}` desliga; `POST /auth/2fa/recovery-codes {code}` gera códigos novos;
  - `GET /auth/security` resume tudo; `GET /auth/me` traz `emailVerified` e `twoFactorEnabled`.
- **Aviso de aparelho novo**: cada login guarda o aparelho (o `X-Device-Id`, ou o navegador quando falta) como hash com sal, na tabela `app_login_device`. Num aparelho que a conta nunca usou, sai um e-mail "Novo acesso à sua conta" com o navegador e o horário (ex.: "Chrome no Android"). O primeiro aparelho, o do cadastro, não gera aviso.
- Os e-mails da conta (`AccountMailer`) saem numa thread própria: um servidor de e-mail lento ou fora do ar nunca atrasa nem derruba um login.
- E-mails e mensagens de erro da conta agora em português. O link de "esqueci minha senha" abre `/redefinir-senha?token=…`.
- Teste: `AccountSecurityIntegrationTest`.

## 66. Página inicial pública

- `GET /api/v1/public/overview` (sem login, `PublicService`):
  - `accounts` (contas criadas), `activePlayers` (jogadores nos mundos abertos);
  - `worlds`: cada mundo com jogadores, tribos, velocidade, início, dias e vencedor; abertos primeiro, o mais cheio no topo;
  - `featuredWorldId`, `topPlayers` (10) e `topTribes` (5) do mundo aberto mais cheio;
  - `winners`: os três últimos vencedores do hall da fama.
- `GET /api/v1/public/worlds/{id}/ranking`: 50 jogadores e 20 tribos de um mundo.
- As respostas ficam guardadas por 60 segundos, porque qualquer visitante pode pedir.
- O ranking reaproveita o de `TribeService` (`publicRanking`, sem as marcas de "você"); o hall da fama, `FameService.hall()`.
- Teste: `PublicPagesIntegrationTest`.

## 67. Mundos com regras diferentes

- Cada mundo guarda as suas regras (`game_world`, migração `059-world-rules`): `hero_enabled`, `night_enabled`, `morale_enabled`, `events_enabled` (todas ligadas por padrão), `beginner_protection_hours` e `invite_code`.
- As regras são aplicadas em um lugar só, `WorldRules`:
  - **sem noite**: a defesa nunca ganha o bônus noturno;
  - **sem moral**: o ataque sempre vale 100%;
  - **sem eventos**: nenhum evento roda (nem o bônus de construção, recrutamento ou saque), e `GET /worlds/{id}/events` vem vazio;
  - **sem herói**: recrutar o Herói → `409 HERO_DISABLED`.
- **Proteção de iniciante do mundo**: em horas reais, de 0 a 240. Sem ela, vale a do servidor (`BEGINNER_PROTECTION`), dividida pela velocidade do mundo.
- **Mundo privado** (com `invite_code`):
  - não aparece na lista para quem não entrou nele, nem nas páginas públicas;
  - `GET /api/v1/game/invites/{code}` mostra o mundo (`404 INVITE_NOT_FOUND` se o código não existe);
  - para entrar, `POST /worlds/{id}/join` precisa do `inviteCode` certo (`403 WORLD_PRIVATE`).
- Administração:
  - `POST /api/v1/admin/worlds` aceita `hero`, `night`, `morale`, `events`, `beginnerProtectionHours` e `privateWorld`;
  - `POST /api/v1/admin/worlds/{id}/invite` troca o link (o antigo para de funcionar; `409 WORLD_PUBLIC` num mundo aberto).
- `WorldResponse` e `AdminWorld` trazem `rules` (`hero`, `night`, `morale`, `events`, `beginnerProtectionHours`, `privateWorld`).
- Teste: `WorldRulesIntegrationTest`.

## 68. Notificações no celular (Web Push)

- Pacote `push`. Sem biblioteca externa: `WebPushCrypto` faz com o próprio Java a criptografia das mensagens (RFC 8291, `aes128gcm`) e a assinatura VAPID (RFC 8292, ES256). O teste `WebPushCryptoTest` confere o resultado byte a byte com o exemplo da RFC.
- Endpoints (`/api/v1/push`):
  - `GET /config` (sem login): a chave pública VAPID com que o navegador se inscreve;
  - `POST /subscriptions` com o JSON da inscrição do navegador (`endpoint`, `keys.p256dh`, `keys.auth`); `POST /subscriptions/remove {endpoint}`;
  - `GET /`: preferências e aparelhos; `PUT /preferences {attacks, builds, recruits, messages, support}`;
  - `POST /test`: manda uma notificação de teste e diz quantos aparelhos receberam.
- Tabelas `app_push_subscription` (até 10 aparelhos por conta) e `app_push_settings` (migração `060-web-push`).
- O servidor só envia para os serviços de notificação dos navegadores (Google, Mozilla, Microsoft, Apple; `PUSH_ALLOWED_HOSTS`), nunca para um endereço inventado (`400 PUSH_BAD_ENDPOINT`).
- Quando o serviço responde 404 ou 410 (permissão retirada, app desinstalado), o aparelho é esquecido.
- O que gera notificação:
  - **ataque chegando**: quem ataca, a aldeia e a hora de chegada (horário de Brasília), com urgência alta;
  - **mensagem**: nova conversa, resposta ou circular da tribo (menos para quem bloqueou o autor);
  - **pedido de apoio**: para os outros membros da tribo;
  - **construção pronta** e **recrutamento pronto**: `QueueWatcher` olha a cada 30 segundos os pedidos que terminam no próximo minuto e meio, e manda no segundo certo. Pedido cancelado não gera aviso.
- As mensagens saem numa thread própria, depois que a ação foi gravada: um serviço lento nunca atrasa um clique.
- Configuração: `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT`. Sem as chaves, o servidor gera umas temporárias e mostra no log.
- Testes: `WebPushCryptoTest`, e `PushIntegrationTest`, com um serviço de notificação falso que decifra o que recebe.

## 69. Servidor tranquilo

- **Erros do navegador** (pacote `ops`, tabela `client_error`, migração `061-client-errors`):
  - `POST /api/v1/client-errors {message, stack, url, release, kind}`, sem login (com login, guarda quem viu); no máximo 20 por minuto por endereço (`RATE_LIMIT_CLIENT_ERRORS_PER_MINUTE`);
  - erros iguais viram uma entrada só, com contagem e número de jogadores: a "impressão digital" ignora ids, números, linha/coluna e o hash do build;
  - ignora ruído de extensões do navegador e o aviso do `ResizeObserver`; o endereço é guardado sem a query (tokens de links não vão parar no banco); no máximo 2000 tipos de erro;
  - administração: `GET /api/v1/admin/client-errors?resolved=false|true`, `POST /api/v1/admin/client-errors/{id}/resolve`, `POST /api/v1/admin/client-errors/resolve-all`. Um erro resolvido que acontece de novo volta a ficar aberto. `GET /api/v1/admin/overview` traz `clientErrors`.
  - Teste: `ClientErrorIntegrationTest`.
- **Cópias de segurança e alertas** (`deploy/ops`, serviços `backup` e `watchdog` do `compose.yaml`):
  - `backup.sh`: `pg_dump` todo dia às `BACKUP_TIME`, confere se a cópia abre, criptografa com `BACKUP_PASSPHRASE` (AES-256), guarda `BACKUP_KEEP_DAYS` dias e manda para um bucket S3 com rclone (`BACKUP_REMOTE`, `BACKUP_S3_*`). `backup.sh agora` faz uma cópia na hora;
  - `restore.sh`: restaura um arquivo local ou da nuvem (`restore.sh nuvem` lista as cópias);
  - `watchdog.sh`: confere a API (`/actuator/health/readiness`) e o site (`/healthz`) a cada minuto; avisa quando cai (3 falhas seguidas) e quando volta, com o tempo fora; avisa também disco acima de 90% e cópia com mais de 26 horas;
  - `notify.sh`: avisos no Telegram (`TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`) e/ou num webhook do Discord, Slack ou Google Chat (`ALERT_WEBHOOK_URL`).
- **Teste de carga**: `loadtest/jogo.js` (k6). Cada usuário virtual cria uma conta, entra num mundo e joga: aldeia, filas, mapa, relatórios, ranking e construções. Num computador de 4 núcleos, com a API e o Postgres juntos:

  | Jogadores ao mesmo tempo | Requisições/s | 95% das respostas em | Erros |
  |---|---|---|---|
  | 50 | 27 | 61 ms | 0% |
  | 200 | 73 | 78 ms | 0% |

- Como usar tudo isso: `DEPLOY.md`, seções 7 a 10.

## 70. Inglês e espanhol

- O site traduz as telas para inglês e espanhol no navegador (veja "Inglês e espanhol" no README do front). Nomes de edifícios, tropas, pesquisas, missões, conquistas e eventos que a API envia em português são traduzidos pelo dicionário do site, então a API não mudou.
- Continuam em português: os e-mails (confirmação, senha nova, aparelho novo), as notificações push e as mensagens de erro da API.

## 71. Enciclopédia

`GET /api/v1/game/encyclopedia` (público, sem token) devolve as regras do jogo como tabelas de consulta, montadas a partir das mesmas classes que o jogo usa:

- `buildings`: cada edifício com requisitos e, para cada nível, custo, tempo (velocidade 1, Salão no nível 1), população, pontos e efeitos.
- `units`: atributos, custo, população, velocidade, tempo base, edifício/nível exigido e a pesquisa que libera a tropa.
- `research`: categoria, pré-requisito, descrição e custo/tempo/nível de edifício por nível.
- `combat`: sorte máxima, defesa básica da aldeia, bônus da Paliçada, noite, moral mínima, feridos e as regras de lealdade e Emissário.

A resposta é calculada uma vez na subida do servidor.

## 72. Tempo real

`GET /api/v1/realtime` (com `Authorization: Bearer`) abre um fluxo `text/event-stream` (SSE) para a conta:

- O primeiro evento é `hello`. Um comentário `ping` sai a cada 25 s (`app.realtime.heartbeat-ms`) para manter a ligação aberta. O fluxo dura 30 minutos e o site abre outro; cada conta pode ter até 6 fluxos (abas) abertos — o mais antigo fecha.
- Os eventos só dizem **o que** mudou, com dados mínimos; o site busca os detalhes nos endpoints de sempre:

  | Evento | Para quem | Dados |
  |---|---|---|
  | `attack` | o dono da aldeia atacada | `villageId` |
  | `tribe-incoming` | os colegas de tribo do atacado | `villageId` |
  | `report` | o dono do relatório novo | `kind`, `worldId` |
  | `chat` | os membros da tribo (falas e avisos do sistema) | `tribeId` |
  | `message` | os destinatários de uma mensagem | `worldId` |
  | `support` | os colegas de tribo, num pedido de apoio | `villageId` |

- Dentro de uma transação, o evento só sai depois do commit, para o site nunca buscar um dado que ainda não foi gravado.
- Sem token ou com token inválido: 401.
- Atrás de um proxy, o fluxo precisa passar sem buffer (o servidor envia `X-Accel-Buffering: no`; veja o nginx do front).

## 73. Temporadas

Uma temporada é um mundo com `season_number` e `season_ends_at`. Ela é criada em `POST /api/v1/admin/worlds` com `seasonDays` (de 3 a 90); o número segue a sequência do servidor.

- **Fim:** a checagem de domínio (a cada minuto) também fecha a temporada cujo prazo passou. `endedAt` passa a ser o prazo, e a tribo com mais pontos é a vencedora (se uma tribo vencer por domínio antes, vale o domínio). O Hall da Fama registra o mundo com `season`.
- **Classificação final:** ao fechar, a classificação é gravada (`game_world.season_result`) e não muda mais.
- **Prêmios** (`account_season_reward`, um por conta, temporada e tipo, dados uma única vez):
  - `PROFILE` pela posição do jogador: `GOLD` (1º), `SILVER` (2º–3º), `BRONZE` (4º–10º), `WOOD` (os demais com aldeia);
  - `CREST` para os membros das três melhores tribos: `GOLD`, `SILVER`, `BRONZE`.
- **Endpoints:**
  - `GET /api/v1/game/worlds/{worldId}/season`: classificação (ao vivo ou final), top 10 jogadores, tribos, a sua posição e a da sua tribo, e a lista de prêmios. 404 `SEASON_NOT_FOUND` num mundo normal.
  - `GET /api/v1/account/seasons`: as molduras da conta, as escolhidas e as temporadas abertas.
  - `PUT /api/v1/account/frames` com `{profileFrameId, crestFrameId}` (null tira a moldura): só molduras da própria conta (404 `FRAME_NOT_FOUND`) e cada uma no seu lugar (400 `FRAME_KIND`).
- O perfil do jogador (`GET /api/v1/game/players/{id}`) traz `frames` com as molduras que a conta dele escolheu; `WorldResponse` traz `season` e `seasonEndsAt`.

## 74. Brasão na lista de recrutamento

- `GET /api/v1/game/worlds/{worldId}/recruiting` agora traz o `crest` de cada tribo (mesmo formato do brasão no perfil da tribo), para a lista de tribos recrutando desenhar o brasão ao lado do nome.

## 75. Diplomacia com acordos

- A marcação de antes continua: cada tribo marca outra como aliada, pacto de não agressão ou inimiga só do seu lado (`PUT /tribes/{id}/relations/{otherId}`).
- **Acordo das duas tribos:** uma tribo propõe aliança (`ALLY`) ou pacto de não agressão (`NAP`) e a outra aceita. Ao aceitar, as duas ficam marcadas do mesmo jeito. Se a outra tribo já tinha proposto a mesma coisa, propor de volta fecha o acordo na hora. Inimizade não precisa de proposta.
- Proposta, aceite, recusa e retirada ficam no Histórico das duas tribos (filtro Diplomacia). A tribo que recebe a proposta e as duas tribos, quando o acordo fecha, ganham um aviso no chat da tribo.
- Quem tem a permissão Diplomacia propõe, aceita, recusa e retira; qualquer membro vê a tela.
- **Endpoints:**
  - `GET /api/v1/game/tribes/{tribeId}/diplomacy`: `relations` com cada outra tribo, `ours` (como marcamos), `theirs` (como ela nos marca) e `mutual`; `received` e `sent` com as propostas; `canEdit`.
  - `POST /api/v1/game/tribes/{tribeId}/diplomacy/proposals` com `{otherTribeId, type}`. 400 `PACT_TYPE` para outro tipo; 409 `PACT_EXISTS` se o acordo já existe.
  - `POST /api/v1/game/diplomacy/proposals/{id}/accept`: só a tribo que recebeu.
  - `DELETE /api/v1/game/diplomacy/proposals/{id}?tribeId=`: recusa (tribo que recebeu) ou retira (tribo que propôs).
- Dissolver uma tribo apaga as propostas dela.

## 76. Guerras declaradas

- Quem tem a permissão Diplomacia declara guerra a outra tribo do mundo, com um motivo opcional (até 200 letras). Só pode haver uma guerra ativa entre duas tribos.
- Ao declarar, as duas tribos passam a se marcar como inimigas e as propostas de acordo entre elas são canceladas.
- **Placar:** cada ataque entre membros das duas tribos conta para o lado de quem atacou: ataques, tropas derrotadas (população das tropas mortas, atacando ou defendendo), saque e aldeias tomadas. Cada jogador também soma o que fez pelo seu lado, e a página mostra os 5 melhores de cada lado.
- **Paz:** um lado oferece paz e o outro aceita (ou recusa). Quem ofereceu pode retirar a oferta. Com a paz, a guerra termina e as marcações de inimigo das duas tribos somem.
- Se uma das tribos for dissolvida, a guerra termina sozinha. Nomes e siglas ficam guardados, para a guerra antiga continuar legível.
- Declaração, oferta de paz, recusa e fim (com o placar final) ficam no Histórico das duas tribos, com o novo tipo `WAR` (filtro Guerra), e também aparecem no chat da tribo.
- **Endpoints:**
  - `GET /api/v1/game/worlds/{worldId}/wars`: as guerras ativas do mundo e as 20 últimas encerradas;
  - `GET /api/v1/game/tribes/{tribeId}/wars`: todas as guerras de uma tribo;
  - `GET /api/v1/game/wars/{warId}`: uma guerra com os dois lados (`a` declarou, `b` recebeu), `mySide`, `canAct` e `peaceOfferedBy`;
  - `POST /api/v1/game/tribes/{tribeId}/wars` com `{otherTribeId, reason}`: 201. 409 `WAR_EXISTS` se já estão em guerra;
  - `POST /api/v1/game/wars/{warId}/peace?tribeId=`: oferece paz, ou aceita a do outro lado. 409 `PEACE_PENDING` se a sua tribo já ofereceu;
  - `DELETE /api/v1/game/wars/{warId}/peace?tribeId=`: retira a sua oferta ou recusa a do outro lado.

## 77. Enquetes na tribo

- Nova permissão de cargo `POLLS` ("Abrir enquetes"). O fundador e os líderes já têm.
- Uma enquete tem pergunta (3 a 200 letras), de 2 a 6 opções diferentes (até 100 letras cada), escolha única ou várias (`multiple`), voto secreto opcional (`secret`: mostra só as contagens) e prazo de 1, 3 ou 7 dias (`hours` 24, 72 ou 168) ou sem prazo (`null`). A pergunta e as opções passam pelo filtro de palavras.
- Cada membro vota, muda o voto ou tira o voto enquanto a enquete está aberta. Depois do prazo, ou quando alguém encerra, ela para de aceitar votos e o resultado fica guardado.
- Quem abriu a enquete, ou quem tem a permissão, pode encerrar e apagar. No máximo 10 enquetes abertas por tribo. Abrir e encerrar avisam no chat da tribo.
- **Endpoints:**
  - `GET /api/v1/game/tribes/{tribeId}/polls`: `canCreate`, `waiting` (abertas em que você ainda não votou) e `polls` (abertas e as 20 últimas encerradas), com cada opção, os votos, se é sua e quem votou (vazio quando é secreta);
  - `POST /api/v1/game/tribes/{tribeId}/polls` com `{question, options, multiple, secret, hours}`: 201;
  - `PUT /api/v1/game/polls/{pollId}/vote` com `{optionIds}` (lista vazia tira o voto);
  - `POST /api/v1/game/polls/{pollId}/close` e `DELETE /api/v1/game/polls/{pollId}`.

## 78. Amigos

- Cada jogador tem uma lista de amigos por mundo (até 100). Um pedido vira amizade quando o outro aceita; se os dois pedirem um ao outro, a amizade sai na hora.
- Não dá para pedir a si mesmo (`FRIEND_SELF`), a quem bloqueou você ou foi bloqueado por você (`FRIEND_BLOCKED`), nem repetir um pedido (`FRIEND_PENDING`) ou uma amizade que já existe (`FRIEND_EXISTS`).
- **Presença:** um amigo está online quando tem o canal de tempo real aberto. Quando ele fecha o último, o servidor guarda a hora ("visto há…"). Esse horário fica só na memória e some se o servidor reiniciar.
- Pedidos, aceites e amizades desfeitas chegam pelo canal de tempo real com o evento `friends`.
- O perfil de jogador (`GET /players/{id}`) ganhou o campo `friend` com `status` (`NONE`, `SENT`, `RECEIVED` ou `FRIEND`) e o `requestId`.
- **Endpoints:**
  - `GET /api/v1/game/worlds/{worldId}/friends`: `online` (quantos amigos online), `friends` (online primeiro), `received` e `sent`;
  - `POST /api/v1/game/worlds/{worldId}/friends` com `{playerName}`: 201;
  - `POST /api/v1/game/friends/{id}/accept`;
  - `DELETE /api/v1/game/friends/{id}` recusa, cancela ou desfaz a amizade.

## 79. Busca geral

- `GET /api/v1/game/worlds/{worldId}/search?q=` procura no mundo, de uma vez, **jogadores** (pelo nome), **tribos** (pelo nome ou pela sigla) e **aldeias** (pelo nome). Até 8 de cada. O nome igual vem primeiro, depois os que começam com o texto e por fim os que só o contêm.
- Coordenadas como `500|500`, `500 500`, `500,500` ou `(500|500) K55` são lidas como um ponto do mapa: a resposta traz `x` e `y` e as aldeias num raio de 3 campos, da mais perto para a mais longe.
- Menos de 2 letras devolvem listas vazias. `%` e `_` contam como letras normais.
- Cada jogador vem com tribo, pontos e aldeias. Cada tribo vem com brasão e número de membros. Cada aldeia vem com coordenadas, pontos, dono e tribo do dono (sem dono quando é bárbara).

## 80. Relatórios de defesa com a aldeia

- Cada item da lista de relatórios (`GET /worlds/{id}/reports`) ganhou `villageId`: nos relatórios de defesa, a sua aldeia que foi atacada (nos outros, `null`). O jogo usa isso para mostrar a aldeia ferida depois de uma defesa perdida.

## 81. Mercador viajante

- O mercador visita cada mundo por 3 horas a cada 8 (o horário depende do mundo). As três ofertas de cada visita são iguais para todos e saem de uma semente do mundo com o número da visita: dar 500, 1.000 ou 2.000 de um recurso e receber 1,5× a 1,9× de outro.
- `GET /villages/{id}/merchant`: `present`, `name`, `leavesAt`, `nextVisitAt` e `offers` (com `stockLeft`, `taken` e `affordable` para esta aldeia).
- `POST /villages/{id}/merchant/{offer}`: faz a troca. Erros: `MERCHANT_AWAY`, `MERCHANT_TAKEN` (já trocou nesta visita), `MERCHANT_SOLD_OUT` (estoque do mundo acabou: 30, 20 e 10), `NOT_ENOUGH_RESOURCES`.
- Tabela `game_merchant_deal` (changelog 067) guarda cada troca, com uma por jogador, visita e oferta. Mundos sem eventos não têm mercador.

## 82. Perfil: medalhas em destaque e mural

- `PUT /worlds/{id}/profile` aceita `featured` (até 3 códigos de medalhas já ganhas; erro `PROFILE_FEATURED`) e `wallOpen`. A resposta e o perfil público (`GET /players/{id}`) trazem `featured`.
- Mural: `GET /players/{id}/wall` (últimas 50 mensagens, com `open`, `canWrite` e `canDelete` por mensagem), `POST /players/{id}/wall` `{text}` e `DELETE /players/{id}/wall/{postId}` (o dono ou quem escreveu).
- Erros: `WALL_CLOSED`, `WALL_BLOCKED` (o dono bloqueou quem escreve), `WALL_TOO_FAST` (30 s entre mensagens no mesmo mural), `WALL_EMPTY`, `WALL_TOO_LONG` (300), `WALL_NOT_YOURS`. O texto passa pelo filtro de palavras, e o dono recebe o evento `wall` em tempo real.
- Changelog 068: colunas `featured_medals` e `wall_open` em `game_player`, e a tabela `game_wall_post`.

## 83. Menções, reações e citações

- Menções: "@Nome" de um membro da tribo no chat (`POST /worlds/{id}/tribe-chat`) ou no fórum (novo tópico e respostas) avisa a pessoa com o evento em tempo real `mention` (`from`, `where`, `text`) e uma notificação push. Vale o nome inteiro, sem diferença de maiúsculas, e nunca o próprio autor.
- Citações: o chat aceita `quoteId` (id da linha) e o fórum `quoteId` (id do post, no mesmo tópico). As respostas trazem `quote` (`author`, `excerpt` com até 120 caracteres). Erros: `CHAT_QUOTE_NOT_FOUND`, `FORUM_QUOTE_NOT_FOUND`.
- Reações: `POST /worlds/{id}/reactions` `{target, code}` liga ou desliga a sua reação. `target` é `CHAT:<id>` ou `FORUM:<id>` (só da sua tribo); `code` é SWORD, SHIELD, CROWN, FIRE, LAUGH ou TOAST. Linhas do chat e posts do fórum trazem `reactions` (`code`, `count`, `mine`, `who`). Reagir no chat avisa a tribo para atualizar.
- Changelog 069: colunas `quote_id` em `game_tribe_chat` e `quote_post_id` em `game_forum_post`, e a tabela `game_reaction`.

## 84. Bem-vindo de volta

- `POST /worlds/{id}/visit` registra a visita (coluna `last_visit_at`, changelog 070; um substituto não conta). Se a visita anterior foi há 24 horas ou mais, responde `show: true` com `awayHours`, `defensesWon`, `defensesLost`, `attacksMade` (relatórios desde a última visita) e `todos`.
- Cada item de `todos` tem `kind`: ATTACKS (ataques a caminho, com a primeira aldeia alvo), LOST (defesas perdidas), REPORTS (não lidos), DAILY (baú disponível), QUESTS (recompensas prontas), FULL (armazém acima de 90%) e IDLE (aldeia sem construção na fila). Mais `count`, `villageId` e `villageName`, quando houver aldeia. No máximo 12 itens.
