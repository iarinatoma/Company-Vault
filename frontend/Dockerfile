# Stage 1: Build Angular
FROM node:22-alpine AS build
WORKDIR /app

COPY package*.json ./
RUN npm ci

COPY . .
RUN npm run build

# Stage 2: Copy static files into a lightweight image (served by Caddy)
FROM alpine:3.21
WORKDIR /srv
COPY --from=build /app/dist/frontend/browser /srv
