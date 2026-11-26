FROM node:20-slim

WORKDIR /app
COPY package.json ./
COPY lib ./lib
COPY server.mjs ./

# Install firebase-admin only if App Check is required; standalone Node HTTP requires no extra packages
RUN npm install --omit=dev --ignore-scripts

ENV NODE_ENV=production
ENV PORT=8080
EXPOSE 8080

CMD ["node", "server.mjs"]
