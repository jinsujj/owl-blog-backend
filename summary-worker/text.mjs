// Editor.js 본문(JSON)을 요약용 평문으로 바꾸고, 모델이 돌려준 요약을 다듬는다.

const MAX_CHARS = 40000;

const strip = (html = '') =>
	String(html)
		.replace(/<br\s*\/?>/gi, '\n')
		.replace(/<[^>]*>/g, '')
		.replace(/&nbsp;/g, ' ')
		.replace(/&lt;/g, '<')
		.replace(/&gt;/g, '>')
		.replace(/&quot;/g, '"')
		.replace(/&#39;/g, "'")
		.replace(/&amp;/g, '&')
		.trim();

const listLines = (items = [], depth = 0) =>
	items.flatMap((item) => {
		const it = typeof item === 'string' ? { content: item } : item;
		return [`${'  '.repeat(depth)}- ${strip(it.content)}`, ...listLines(it.items, depth + 1)];
	});

const blockLines = ({ type, data = {} }) => {
	switch (type) {
		case 'paragraph':
			return [strip(data.text)];
		case 'header':
		case 'customHeader':
			return [`## ${strip(data.text)}`];
		case 'list':
			return listLines(data.items);
		case 'code':
			return ['```', data.code ?? '', '```'];
		case 'table':
			return (data.content ?? []).map((row) => row.map(strip).join(' | '));
		case 'warning':
			return [strip(`${data.title ?? ''} ${data.message ?? ''}`)];
		case 'image':
			return data.caption ? [`[그림] ${strip(data.caption)}`] : [];
		case 'customLink':
			return data.title ? [`[링크] ${strip(data.title)}`] : [];
		default:
			return [];
	}
};

// 본문을 평문으로. 너무 길면 앞부분만 쓰고 truncated로 알린다.
export const toPlainText = (content) => {
	const data = typeof content === 'string' ? JSON.parse(content) : content;
	const text = (data?.blocks ?? []).flatMap(blockLines).filter((line) => line !== '').join('\n');
	return text.length > MAX_CHARS
		? { text: text.slice(0, MAX_CHARS), truncated: true }
		: { text, truncated: false };
};

// 모델 출력에서 줄바꿈·앞뒤 따옴표를 걷어 한 덩어리 요약으로 만든다.
export const cleanSummary = (raw = '') =>
	raw
		.replace(/\s+/g, ' ')
		.trim()
		.replace(/^["'“”‘’「」]+|["'“”‘’「」]+$/g, '')
		.trim();
