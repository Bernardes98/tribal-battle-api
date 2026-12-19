# Colocar o jogo online

Este guia põe o jogo inteiro num servidor só: banco de dados, API, páginas e HTTPS.
Tudo roda em contêineres Docker, descritos em `deploy/compose.yaml`.

```
navegador ──HTTPS──> Caddy ──> nginx (páginas + /api) ──> API ──> PostgreSQL
```

- **Caddy** recebe o tráfego nas portas 80 e 443 e busca e renova o certificado HTTPS sozinho.
- **nginx** (imagem do repositório `tribal-battle`) serve as páginas e repassa `/api` para a API. Páginas e API ficam no mesmo endereço, então não há configuração de CORS para acertar.
- **API** e **PostgreSQL** não ficam expostos na internet.

## 1. O que você precisa

- Um servidor Linux (VPS) com pelo menos **2 GB de RAM** e 20 GB de disco. Ubuntu 24.04 serve bem.
- Um **domínio** (por exemplo `jogo.seudominio.com.br`), com um registro **A** apontando para o IP do servidor.
- As portas **80** e **443** liberadas no firewall do provedor.

## 2. Preparar o servidor

Entre no servidor por SSH e instale o Docker:

```bash
curl -fsSL https://get.docker.com | sh
```

Baixe os dois repositórios **lado a lado**, na mesma pasta:

```bash
git clone https://github.com/bernardes98/tribal-battle-api.git
```

```bash
git clone https://github.com/bernardes98/tribal-battle.git
```

(Se os repositórios forem privados, use um token de acesso do GitHub ou uma chave SSH de deploy.)

## 3. Configurar

```bash
cd tribal-battle-api/deploy && cp .env.example .env
```

Abra o `.env` (por exemplo com `nano .env`) e preencha:

| Variável | O que pôr |
|---|---|
| `SITE_ADDRESS` | o domínio, sem `https://` (ex.: `jogo.seudominio.com.br`) |
| `PUBLIC_URL` | o endereço completo (ex.: `https://jogo.seudominio.com.br`) |
| `POSTGRES_PASSWORD` | uma senha longa; gere com `openssl rand -base64 24` |
| `MULTI_ACCOUNT_SALT` | gere com `openssl rand -hex 32` e **não mude depois** (mudar esquece os aparelhos já vistos) |
| `ADMIN_EMAILS` | o seu e-mail; é a conta que abre o painel de administração |
| `SMTP_*`, `MAIL_FROM` | um serviço de e-mail (Brevo, Amazon SES, Mailgun, o do seu domínio…), para confirmar contas, "esqueci minha senha" e avisos de acesso novo. Pode ficar para depois: o resto do jogo funciona sem |
| `REQUIRE_EMAIL_VERIFICATION` | `true` depois que o e-mail estiver funcionando: a conta só entra num mundo após confirmar o e-mail, o que dificulta contas falsas em massa |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY` | as chaves das notificações no celular. Gere uma vez com `npx web-push generate-vapid-keys` (precisa do Node) e **não mude depois**. Sem elas o servidor inventa chaves a cada reinício e os aparelhos param de receber até ligarem as notificações de novo. Se não tiver Node, suba sem elas: o log da API (`docker compose logs api`) mostra um par pronto para copiar |
| `VAPID_SUBJECT` | `mailto:` com o seu e-mail; os serviços de notificação do Google, Apple e Mozilla usam para falar com você se algo der errado |

## 4. Subir

```bash
docker compose up -d --build
```

A primeira vez demora alguns minutos: as imagens são construídas e o banco recebe todas as tabelas.
Acompanhe com:

```bash
docker compose ps
```

Quando `api` e `web` aparecerem como `healthy`, abra o seu domínio no navegador.

## 5. Primeiros passos no jogo

1. Crie a sua conta com o mesmo e-mail que pôs em `ADMIN_EMAILS`.
2. Na lista de mundos aparece o link **Administração**.
3. Lá você abre novos mundos, acompanha as denúncias, suspende contas e edita o filtro de palavras.

## 6. Atualizar para uma versão nova

```bash
cd ~/tribal-battle && git pull
```

```bash
cd ~/tribal-battle-api && git pull && cd deploy && docker compose up -d --build
```

As mudanças no banco são aplicadas sozinhas quando a API sobe (Liquibase). Os dados ficam no volume `postgres_data` e não se perdem ao recriar os contêineres.

## 7. Cópias de segurança

O serviço `backup` copia o banco **todo dia às 4h** (horário de Brasília; mude com `BACKUP_TIME`). Antes de guardar, ele confere se a cópia abre. As cópias ficam 7 dias no servidor (`BACKUP_KEEP_DAYS`), no volume `backups`.

### Mandar as cópias para a nuvem

Uma cópia que só existe no servidor some junto com ele. Crie um bucket num armazenamento compatível com S3 e preencha no `.env`:

| Serviço | `BACKUP_S3_PROVIDER` | `BACKUP_S3_ENDPOINT` |
|---|---|---|
| Cloudflare R2 (10 GB grátis) | `Cloudflare` | `https://ID-DA-CONTA.r2.cloudflarestorage.com` |
| Backblaze B2 | `Other` | `https://s3.REGIAO.backblazeb2.com` |
| AWS S3 | `AWS` | deixe vazio e ponha a região em `BACKUP_S3_REGION` |

```
BACKUP_REMOTE=nuvem:NOME-DO-BUCKET/tribal-battle
BACKUP_S3_ACCESS_KEY=...
BACKUP_S3_SECRET_KEY=...
BACKUP_PASSPHRASE=uma-frase-longa-que-voce-guarda-em-outro-lugar
```

Com `BACKUP_PASSPHRASE`, as cópias saem do servidor criptografadas (AES-256). **Guarde essa senha fora do servidor**: sem ela, nenhuma cópia abre. Na nuvem, as cópias ficam 30 dias (`BACKUP_REMOTE_KEEP_DAYS`).

Fazer uma cópia agora e ver se deu certo:

```bash
docker compose run --rm backup /ops/backup.sh agora
```

### Restaurar uma cópia (apaga os dados atuais)

```bash
docker compose exec backup ls /backups
```

```bash
docker compose stop api
```

```bash
docker compose run --rm backup /ops/restore.sh tribal-battle-AAAA-MM-DD_0400.dump.enc
```

```bash
docker compose start api
```

Se o servidor inteiro se perdeu, num servidor novo: suba só o banco (`docker compose up -d postgres`), veja as cópias da nuvem com `docker compose run --rm backup /ops/restore.sh nuvem` e restaure com `docker compose run --rm backup /ops/restore.sh nuvem NOME-DO-ARQUIVO`. Depois, `docker compose up -d`.

## 8. Avisos quando o jogo cai

O serviço `watchdog` confere o jogo a cada minuto. Depois de 3 falhas seguidas, avisa que o jogo está **fora do ar**, e avisa de novo quando ele **volta**, dizendo quanto tempo ficou fora. Também avisa quando o disco passa de 90% e quando a última cópia de segurança tem mais de 26 horas.

Os avisos vão para o Telegram ou para um canal do Discord/Slack:

- **Telegram**: fale com o @BotFather, crie um bot e copie o token para `TELEGRAM_BOT_TOKEN`. Mande qualquer mensagem para o seu bot e descubra o seu número com o @userinfobot: ele vai em `TELEGRAM_CHAT_ID`.
- **Discord**: no canal, *Editar canal → Integrações → Webhooks → Novo webhook*, copie a URL para `ALERT_WEBHOOK_URL`.

Ao subir, o vigia manda "Vigia ligado": se a mensagem chegou, está tudo certo.

O vigia roda no próprio servidor, então não avisa se o **servidor inteiro** cair. Para isso, cadastre o endereço `https://SEU-DOMINIO/healthz` num monitor de fora, grátis: UptimeRobot ou Better Stack. Eles conferem a cada 5 minutos e mandam e-mail ou mensagem.

## 9. Erros no navegador dos jogadores

Quando uma tela quebra no navegador de alguém, o site mostra "Algo deu errado nesta tela" com um botão para recarregar, e manda o erro para o servidor. Os erros aparecem em **Administração → Erros do site**, agrupados: o mesmo erro aparece uma vez, com quantas vezes aconteceu e para quantos jogadores. Marque como resolvido depois de corrigir; se ele voltar, reaparece.

## 10. Teste de carga

Para saber quantos jogadores o servidor aguenta, use o [k6](https://k6.io) com o roteiro `loadtest/jogo.js`. Cada usuário virtual cria uma conta, entra num mundo e joga: abre a aldeia, o mapa, os relatórios e o ranking, e manda construir.

Rode de **outro computador**, contra um servidor de teste (não o de produção: o teste cria contas). No servidor de teste, ponha `RATE_LIMIT_ENABLED=false` no serviço `api` para o cadastro em massa não ser barrado.

```bash
docker run --rm -i -e BASE_URL=https://teste.seudominio.com.br -e USERS=100 -e DURATION=5m grafana/k6 run - < loadtest/jogo.js
```

No fim, o k6 mostra o tempo de resposta (`http_req_duration`: `p(95)` é o tempo em que 95% das respostas chegaram) e a taxa de erros (`http_req_failed`). O teste passa se 95% das respostas vierem em menos de 0,8 s e menos de 1% der erro. Aumente `USERS` até ele começar a falhar: esse é o limite do servidor.

## 11. Quando algo não funciona

- Ver o que a API está dizendo:

  ```bash
  docker compose logs -f api
  ```

- O HTTPS não sai: confira se o domínio já aponta para o servidor e se as portas 80 e 443 estão abertas. Veja `docker compose logs caddy`.
- Testar sem domínio: ponha `SITE_ADDRESS=:80` e `PUBLIC_URL=http://IP-DO-SERVIDOR`; o jogo abre por HTTP no IP do servidor.

## Integração contínua

Os dois repositórios têm `.github/workflows/ci.yml`. A cada push na `main`, o GitHub:

- na API, roda todos os testes (`./gradlew test`);
- no site, confere os tipos (`tsc`) e faz o build (`vite build`).

O resultado aparece na aba **Actions** de cada repositório e ao lado de cada commit.

Mais detalhes de produção (variáveis, health checks, limites): `PRODUCTION.md`.
