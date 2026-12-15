# syntax=docker/dockerfile:1
# ---- build stage ----
FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# Build-time configuration for module federation (see vite.config.ts)
ARG MFE_BASE=/
ARG TASKS_MFE_ENTRY=http://localhost:5174/remoteEntry.js
ARG NOTIFICATIONS_MFE_ENTRY=http://localhost:5175/remoteEntry.js
ENV MFE_BASE=$MFE_BASE TASKS_MFE_ENTRY=$TASKS_MFE_ENTRY NOTIFICATIONS_MFE_ENTRY=$NOTIFICATIONS_MFE_ENTRY
RUN npm run build

# ---- runtime stage: static files on nginx ----
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
