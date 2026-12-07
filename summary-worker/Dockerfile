FROM node:22-slim
WORKDIR /app
COPY package.json package-lock.json ./
# API가 실패하면 Claude Code 인증 세션으로 요약하므로 CLI도 함께 설치한다
RUN npm ci --omit=dev && npm install -g @anthropic-ai/claude-code@2.1.337 && npm cache clean --force
COPY text.mjs worker.mjs ./
USER node
CMD ["node", "worker.mjs"]
