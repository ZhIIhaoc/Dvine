# DVINE Project Docker Quick Start Guide

Launch both frontend, backend and database services with one command.

## Prerequisites

- Docker
- Docker Compose

## Port

- Backend: 8080
- Frontend: 5173
- Database: 3306

## Quick Start

Create a private root `.env` using the [quick start](README.md#quick-start). Then run this command in the repository root:

```bash
# Build and start all services
docker compose up --build
```

## Access Applications
- **Frontend Application**: http://localhost:5173
- **Backend API**: http://localhost:8080
