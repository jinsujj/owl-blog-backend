import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanSummary, toPlainText } from './text.mjs';

test('Editor.js 블록을 평문으로 바꾼다', () => {
	const content = JSON.stringify({
		blocks: [
			{ type: 'header', data: { text: '제목&nbsp;', level: 2 } },
			{ type: 'paragraph', data: { text: '<b>굵게</b> 그리고 &lt;태그&gt;' } },
			{ type: 'list', data: { style: 'unordered', items: [{ content: '하나', items: [{ content: '둘', items: [] }] }] } },
			{ type: 'code', data: { code: 'a < b' } },
			{ type: 'table', data: { content: [['칸1', '<i>칸2</i>']] } },
			{ type: 'image', data: { caption: '' } },
			{ type: 'delimiter', data: {} },
		],
	});
	const { text, truncated } = toPlainText(content);
	assert.equal(truncated, false);
	assert.equal(text, ['## 제목', '굵게 그리고 <태그>', '- 하나', '  - 둘', '```', 'a < b', '```', '칸1 | 칸2'].join('\n'));
});

test('너무 긴 본문은 앞부분만 쓰고 알린다', () => {
	const content = { blocks: [{ type: 'paragraph', data: { text: 'x'.repeat(50000) } }] };
	const { text, truncated } = toPlainText(content);
	assert.equal(truncated, true);
	assert.equal(text.length, 40000);
});

test('요약 앞뒤 따옴표와 줄바꿈을 걷어낸다', () => {
	assert.equal(cleanSummary('"첫 문장입니다.\n둘째 문장입니다."\n'), '첫 문장입니다. 둘째 문장입니다.');
});
