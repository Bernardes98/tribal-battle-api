// Teste de carga do Tribal Battle (k6: https://k6.io).
//
//   k6 run -e BASE_URL=https://jogo.seudominio.com.br -e USERS=50 loadtest/jogo.js
//   docker run --rm -i --network host -e BASE_URL=http://localhost:8080 grafana/k6 run - < loadtest/jogo.js
//
// Cada usuário virtual cria uma conta, entra num mundo e joga como uma pessoa: abre a aldeia,
// o mapa, os relatórios, olha o ranking e manda construir, com pausas de 2 a 6 segundos.
// O cadastro tem limite por endereço (5 por minuto). Para testar com muita gente, rode contra
// um servidor de teste com RATE_LIMIT_ENABLED=false; senão o teste espera o limite liberar.
import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend } from 'k6/metrics';

const BASE = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const USERS = Number(__ENV.USERS || 20);
const DURATION = __ENV.DURATION || '3m';
const villageTime = new Trend('tempo_aldeia', true);
const mapTime = new Trend('tempo_mapa', true);

export const options = {
  setupTimeout: '30m',
  scenarios: {
    jogadores: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: USERS },
        { duration: DURATION, target: USERS },
        { duration: '20s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'], // menos de 1% de erros
    http_req_duration: ['p(95)<800'], // 95% das respostas em menos de 0,8 s
    tempo_aldeia: ['p(95)<500'],
  },
};

const json = (token) => ({ headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) } });

function post(path, body, token) {
  for (let attempt = 0; attempt < 30; attempt++) {
    const res = http.post(`${BASE}${path}`, JSON.stringify(body), json(token));
    if (res.status !== 429) return res;
    sleep(Number(res.headers['Retry-After'] || 15)); // limite de cadastro: espera e tenta de novo
  }
  throw new Error(`${path}: limite de requisições não liberou`);
}

export function setup() {
  const stamp = Date.now().toString(36);
  const players = [];
  let worldId = null;
  for (let i = 0; i < USERS; i++) {
    const reg = post('/api/v1/auth/register', {
      displayName: `Carga ${i}`,
      email: `carga-${stamp}-${i}@example.com`,
      password: 'senha-de-teste-123',
    });
    if (reg.status !== 201) throw new Error(`cadastro falhou: ${reg.status} ${reg.body}`);
    const token = reg.json('token');
    if (!worldId) {
      const worlds = http.get(`${BASE}/api/v1/game/worlds`, json(token)).json();
      const open = worlds.find((w) => !w.endedAt && !(w.rules && w.rules.privateWorld));
      if (!open) throw new Error('nenhum mundo aberto');
      worldId = open.id;
    }
    const join = post(`/api/v1/game/worlds/${worldId}/join`, { playerName: `Carga${stamp.slice(-4)}${i}` }, token);
    if (join.status !== 201) throw new Error(`entrar no mundo falhou: ${join.status} ${join.body}`);
    players.push({ token, worldId, villageId: join.json('villages.0.id') });
  }
  return { players };
}

const BUILDINGS = ['LUMBER_CAMP', 'QUARRY', 'IRON_MINE', 'WAREHOUSE', 'HOMESTEAD', 'HALL'];

export default function (data) {
  const me = data.players[(__VU - 1) % data.players.length];
  const auth = json(me.token);

  group('aldeia', () => {
    const village = http.get(`${BASE}/api/v1/game/villages/${me.villageId}`, auth);
    villageTime.add(village.timings.duration);
    check(village, { 'aldeia abre': (r) => r.status === 200 });
    http.get(`${BASE}/api/v1/game/worlds/${me.worldId}/unread`, auth);
    http.get(`${BASE}/api/v1/game/villages/${me.villageId}/movements`, auth);
    if (village.status === 200) {
      const v = village.json();
      if (Math.random() < 0.3) {
        const building = BUILDINGS[Math.floor(Math.random() * BUILDINGS.length)];
        const res = http.post(`${BASE}/api/v1/game/villages/${me.villageId}/build`, JSON.stringify({ building }), {
          ...auth,
          responseCallback: http.expectedStatuses(200, 400, 409), // sem recursos ou fila cheia é jogo normal
        });
        check(res, { 'construir responde': (r) => [200, 400, 409].includes(r.status) });
      }
      if (Math.random() < 0.4) {
        const map = http.get(`${BASE}/api/v1/game/worlds/${me.worldId}/map?x=${v.x}&y=${v.y}&radius=15`, auth);
        mapTime.add(map.timings.duration);
        check(map, { 'mapa abre': (r) => r.status === 200 });
      }
    }
  });
  sleep(2 + Math.random() * 2);

  group('notícias', () => {
    if (Math.random() < 0.3) check(http.get(`${BASE}/api/v1/game/worlds/${me.worldId}/reports`, auth), { 'relatórios abrem': (r) => r.status === 200 });
    if (Math.random() < 0.15) check(http.get(`${BASE}/api/v1/game/worlds/${me.worldId}/ranking`, auth), { 'ranking abre': (r) => r.status === 200 });
  });
  sleep(1 + Math.random() * 2);
}
