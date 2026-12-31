// 열린 루프 부하. 응답을 기다리지 않고 정한 속도로 보내며, 정한 시각에 외부의 상황을 바꾼다.
import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

const CREATE_RATE = Number(__ENV.CREATE_RATE);
const MODE = __ENV.MODE;
const RECOVER_AT = Number(__ENV.RECOVER_AT || 0);
const SECONDS = Number(__ENV.SECONDS);
const CHANGE_AT = 6;
const JUDGE_FROM = 10;
const PHASES = ['normal', 'change', 'judge'];

const done = new Counter('done');
const failed = new Counter('failed');

const steady = (name, rate) => ({
  exec: name, executor: 'constant-arrival-rate', rate, timeUnit: '1s',
  duration: `${SECONDS}s`, preAllocatedVUs: rate * 5, gracefulStop: '12s',
});

const thresholds = {};
for (const name of ['create', 'list']) {
  for (const phase of PHASES) {
    thresholds[`http_req_duration{name:${name},phase:${phase}}`] = ['max>=0'];
    thresholds[`done{name:${name},phase:${phase}}`] = ['count>=0'];
    thresholds[`failed{name:${name},phase:${phase}}`] = ['count>=0'];
  }
}

export const options = {
  scenarios: {
    create: steady('create', CREATE_RATE),
    list: steady('list', 50),
    control: { exec: 'control', executor: 'per-vu-iterations', vus: 1, iterations: 1, maxDuration: '120s' },
  },
  thresholds,
  summaryTrendStats: ['med', 'p(99)', 'max', 'count'],
};

function tags(name) {
  const at = exec.instance.currentTestRunDuration / 1000;
  return { name, phase: at < CHANGE_AT ? 'normal' : at < JUDGE_FROM ? 'change' : 'judge' };
}

function record(response, t) {
  done.add(1, t);
  failed.add(response.status === 200 ? 0 : 1, t);
}

export function create() {
  const t = tags('create');
  const headers = { 'X-Request-Id': `${String(exec.scenario.iterationInTest).padStart(36, '0')}` };
  record(http.post('http://app:8080/containers', null, { headers, tags: t, timeout: '10s' }), t);
}

export function list() {
  const t = tags('list');
  record(http.get('http://app:8080/containers', { tags: t, timeout: '10s' }), t);
}

export function control() {
  sleep(CHANGE_AT);
  http.post(`http://external:9090/mode/${MODE}`);
  if (RECOVER_AT) {
    sleep(RECOVER_AT - CHANGE_AT);
    http.post('http://external:9090/mode/normal');
  }
}

export function handleSummary(data) {
  const out = { dropped: (data.metrics.dropped_iterations || { values: { count: 0 } }).values.count };
  for (const name of ['create', 'list']) {
    out[name] = {};
    for (const phase of PHASES) {
      const tag = `{name:${name},phase:${phase}}`;
      const time = data.metrics[`http_req_duration${tag}`].values;
      out[name][phase] = {
        requests: data.metrics[`done${tag}`].values.count,
        failed: data.metrics[`failed${tag}`].values.count,
        p50: time.med, p99: time['p(99)'], max: time.max,
      };
    }
  }
  return { [`/runs/${__ENV.OUT}`]: JSON.stringify(out) };
}
