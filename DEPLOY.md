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

Uma cópia do banco, num arquivo:

```bash
cd ~/tribal-battle-api/deploy && docker compose exec -T postgres pg_dump -U tribal_battle -Fc tribal_battle > ~/backup-$(date +%F).dump
```

Para fazer isso todo dia às 4h, rode `crontab -e` e acrescente:

```
0 4 * * * cd ~/tribal-battle-api/deploy && docker compose exec -T postgres pg_dump -U tribal_battle -Fc tribal_battle > ~/backup-$(date +\%F).dump && find ~ -name 'backup-*.dump' -mtime +14 -delete
```

Copie esses arquivos para fora do servidor de vez em quando (outro computador, um armazenamento na nuvem).

Para restaurar uma cópia (apaga os dados atuais):

```bash
cd ~/tribal-battle-api/deploy && docker compose stop api && docker compose exec -T postgres pg_restore -U tribal_battle -d tribal_battle --clean --if-exists < ~/backup-AAAA-MM-DD.dump && docker compose start api
```

## 8. Quando algo não funciona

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
