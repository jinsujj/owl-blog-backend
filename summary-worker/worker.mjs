// owl 블로그 AI 요약기.
// summary-request {id, title, content}를 받아 요약을 만들고 summary-response {blogId, summary, elapsedTimeSec}로 돌려준다.
// 먼저 Claude API로 요약하고, 키가 없거나 API가 실패하면(크레딧 소진·만료 등) Claude Code 인증 세션으로 넘어간다.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { spawn } from 'node:child_process';
import Anthropic from '@anthropic-ai/sdk';
import { Kafka, logLevel } from 'kafkajs';
import { cleanSummary, toPlainText } from './text.mjs';

const BROKERS = (process.env.KAFKA_BROKERS ?? 'owl-kafka:9092').split(',');
const MODEL = process.env.CLAUDE_MODEL ?? 'claude-opus-5-5';
// 자격 증명 폴더(api-key: Console API 키, token: claude setup-token 장기 토큰)
const SECRETS_DIR = process.env.CLAUDE_SECRETS_DIR ?? '/run/claude';
const CLI_TIMEOUT_MS = 5 * 60 * 1000;
const MAX_SUMMARY_CHARS = 120;

const SYSTEM = [
	'기술 블로그 글의 목록 카드와 검색 결과 설명문에 들어갈 요약을 씁니다.',
	'- 두 문장, 공백 포함 100자 안팎(120자를 넘기지 않습니다)',
	'- 합니다체',
	'- 글이 다룬 문제와 결론을 담고, 제목을 그대로 되풀이하지 않습니다',
	'- 머리말, 따옴표, 마크다운, 줄표 없이 요약 문장만 출력합니다',
].join('\n');

// 자격 증명은 요청마다 읽는다. 파일을 바꾸면 재시작 없이 다음 요청부터 쓴다.
const readSecret = (name) => {
	try {
		return readFileSync(join(SECRETS_DIR, name), 'utf8').trim() || null;
	} catch {
		return null;
	}
};

const summarizeWithApi = async (apiKey, prompt) => {
	const client = new Anthropic({ apiKey });
	const response = await client.beta.messages.create({
		model: MODEL,
		max_tokens: 16000,
		// 안전 분류기가 거절하면 서버가 다른 모델로 이어서 처리한다
		betas: ['server-side-fallback-2026-07-01'],
		fallbacks: 'default',
		output_config: { effort: 'low' },
		system: SYSTEM,
		messages: [{ role: 'user', content: prompt }],
	});
	if (response.stop_reason === 'refusal') throw new Error('refusal');
	const text = response.content
		.filter((block) => block.type === 'text')
		.map((block) => block.text)
		.join('');
	const summary = cleanSummary(text);
	if (!summary) throw new Error(`empty response (stop_reason=${response.stop_reason})`);
	return summary;
};

// Claude Code CLI(-p)로 요약한다. 토큰은 명령줄이 아니라 CLAUDE_CODE_OAUTH_TOKEN 환경 변수로만 넘기고, 도구는 모두 끈다.
const summarizeWithClaudeCode = (prompt) =>
	new Promise((resolve, reject) => {
		const token = readSecret('token');
		if (!token) return reject(new Error('Claude Code 토큰 파일이 없습니다'));
		const env = { ...process.env, CLAUDE_CODE_OAUTH_TOKEN: token };
		delete env.ANTHROPIC_API_KEY;
		const child = spawn(
			'claude',
			['-p', '--output-format', 'text', '--tools', '', '--no-session-persistence', '--system-prompt', SYSTEM],
			{ stdio: ['pipe', 'pipe', 'pipe'], env }
		);
		let out = '';
		let err = '';
		const timer = setTimeout(() => child.kill('SIGKILL'), CLI_TIMEOUT_MS);
		child.stdout.on('data', (chunk) => (out += chunk));
		child.stderr.on('data', (chunk) => (err += chunk));
		child.on('error', (e) => {
			clearTimeout(timer);
			reject(e);
		});
		child.on('close', (code, signal) => {
			clearTimeout(timer);
			const summary = cleanSummary(out);
			if (code === 0 && summary) resolve(summary);
			// CLI는 사용 한도 초과 같은 오류를 표준 출력에 쓰기도 해서 둘 다 남긴다
			else reject(new Error(`claude exited ${code ?? signal}: ${(err.trim() || out.trim()).slice(0, 300)}`));
		});
		child.stdin.end(prompt);
	});

const summarizeOnce = async (id, prompt) => {
	const apiKey = readSecret('api-key');
	if (apiKey) {
		try {
			return { summary: await summarizeWithApi(apiKey, prompt), via: 'api' };
		} catch (e) {
			console.warn(`[${id}] Claude API 실패, Claude Code 인증 세션으로 넘어갑니다: ${e.status ?? ''} ${e.message}`);
		}
	} else {
		console.warn(`[${id}] API 키가 없어 Claude Code 인증 세션으로 요약합니다`);
	}
	return { summary: await summarizeWithClaudeCode(prompt), via: 'claude-code' };
};

// 모델이 글자 수를 정확히 세지 못해 길이를 넘기면, 그 요약을 주고 한 번 더 줄여 달라고 한다
const summarize = async (id, prompt) => {
	const first = await summarizeOnce(id, prompt);
	if (first.summary.length <= MAX_SUMMARY_CHARS) return first;
	const shorter = await summarizeOnce(
		id,
		`다음 요약은 ${first.summary.length}자입니다. 뜻은 그대로 두고 두 문장, 공백 포함 ${MAX_SUMMARY_CHARS}자 안으로 줄여 주세요.\n\n${first.summary}`
	);
	return shorter.summary.length < first.summary.length ? shorter : first;
};

const kafka = new Kafka({ clientId: 'owl-summary-worker', brokers: BROKERS, logLevel: logLevel.WARN });
const producer = kafka.producer();
// CLI 요약은 수십 초가 걸릴 수 있어 세션 시간을 넉넉히 두고, 처리 중에도 하트비트를 보낸다
const consumer = kafka.consumer({ groupId: 'summary-worker', sessionTimeout: 300000, heartbeatInterval: 10000 });

const handle = async (message) => {
	const started = Date.now();
	let request;
	try {
		request = JSON.parse(message.value.toString());
	} catch {
		console.error('잘못된 요청이라 건너뜁니다:', message.value?.toString().slice(0, 200));
		return;
	}
	const { id, title = '', content } = request ?? {};
	if (!id || !content) {
		console.error(`[${id}] 본문이 없는 요청이라 건너뜁니다`);
		return;
	}
	const { text, truncated } = toPlainText(content);
	if (truncated) console.warn(`[${id}] 본문이 길어 앞부분만 요약합니다`);
	const prompt = `제목: ${title}\n\n본문:\n${text}`;

	const { summary, via } = await summarize(id, prompt);
	const elapsedTimeSec = (Date.now() - started) / 1000;
	await producer.send({
		topic: 'summary-response',
		messages: [{ key: String(id), value: JSON.stringify({ blogId: id, summary, elapsedTimeSec }) }],
	});
	console.log(`[${id}] ${via}로 요약 완료 (${summary.length}자, ${elapsedTimeSec.toFixed(1)}초)`);
};

const main = async () => {
	await producer.connect();
	await consumer.connect();
	await consumer.subscribe({ topic: 'summary-request', fromBeginning: false });
	await consumer.run({
		eachMessage: async ({ message, heartbeat }) => {
			const beat = setInterval(() => heartbeat().catch(() => {}), 5000);
			try {
				await handle(message);
			} catch (e) {
				// 한 글이 실패해도 다음 요청은 계속 처리한다
				console.error(`요약 실패: ${e.message}`);
			} finally {
				clearInterval(beat);
			}
		},
	});
	console.log(`요약기 시작: brokers=${BROKERS.join(',')} model=${MODEL}`);
};

const shutdown = async () => {
	await consumer.disconnect().catch(() => {});
	await producer.disconnect().catch(() => {});
	process.exit(0);
};
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);

main().catch((e) => {
	console.error('요약기 시작 실패:', e);
	process.exit(1);
});
