const { app } = require('@azure/functions');

const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Pure priority rule: HIGH if <= 1 day left (or overdue), MEDIUM if <= 3 days, else LOW.
 */
function computePriority(deadline, now = new Date()) {
    const daysLeft = (deadline.getTime() - now.getTime()) / DAY_MS;
    if (daysLeft <= 1) return 'HIGH';
    if (daysLeft <= 3) return 'MEDIUM';
    return 'LOW';
}

async function readDeadline(request) {
    const fromQuery = request.query.get('deadline');
    if (fromQuery) return fromQuery;
    if (request.method === 'POST') {
        try {
            const body = await request.json();
            return body?.deadline;
        } catch {
            return undefined; // empty or non-JSON body
        }
    }
    return undefined;
}

app.http('computePriority', {
    methods: ['GET', 'POST'],
    authLevel: 'anonymous',
    handler: async (request, context) => {
        const raw = await readDeadline(request);
        if (!raw) {
            return { status: 400, jsonBody: { error: "Missing 'deadline' (ISO-8601), as ?deadline= or JSON body" } };
        }
        const deadline = new Date(raw);
        if (Number.isNaN(deadline.getTime())) {
            return { status: 400, jsonBody: { error: `Invalid 'deadline': ${raw}` } };
        }
        const priority = computePriority(deadline);
        context.log(`computePriority deadline=${raw} -> ${priority}`);
        return { jsonBody: { deadline: raw, priority } };
    }
});

module.exports = { computePriority };
