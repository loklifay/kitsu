import { errorMessage } from "./errors";

export class ApiError extends Error {
    readonly status: number;
    constructor(message: string, status: number) {
        super(message);
        this.status = status;
    }
}

// CSRF token from GET /api/status, sent with every mutating request. Cross-origin pages cannot set this
// header without a CORS preflight, which the server never grants, so form-POST and DNS-rebinding
// requests to /upload and the like are rejected.
let csrfToken = "";
export function setCsrf(token: string): void {
    csrfToken = token;
}

/** For XHR uploads (which need progress events and can't go through [request]). */
export function getCsrf(): string {
    return csrfToken;
}

const TIMEOUT_MS = 30_000;

interface RequestOpts {
    body?: unknown;
    raw?: BodyInit;
    signal?: AbortSignal;
}

async function request<T>(method: string, path: string, opts: RequestOpts = {}): Promise<T> {
    const headers: Record<string, string> = {};
    if (method !== "GET" && method !== "HEAD") headers["X-Kitsu-CSRF"] = csrfToken;

    let body: BodyInit | undefined;
    if (opts.raw !== undefined) {
        body = opts.raw;
    } else if (opts.body !== undefined) {
        headers["content-type"] = "application/json";
        body = JSON.stringify(opts.body);
    }

    let res: Response;
    try {
        res = await fetch(path, {
            method,
            headers,
            body,
            credentials: "same-origin",
            signal: opts.signal ?? AbortSignal.timeout(TIMEOUT_MS),
        });
    } catch (err) {
        const timedOut = err instanceof DOMException && err.name === "TimeoutError";
        throw new ApiError(timedOut ? "Превышено время ожидания" : "Нет соединения с сервером", 0);
    }

    if (!res.ok) {
        let code: string | undefined;
        try {
            const data = (await res.json()) as { code?: string };
            if (typeof data?.code === "string") code = data.code;
        } catch {
            /* non-JSON error body */
        }
        throw new ApiError(errorMessage(code, res.status), res.status);
    }

    if (res.status === 204) return undefined as T;
    const contentType = res.headers.get("content-type") ?? "";
    if (contentType.includes("application/json")) return (await res.json()) as T;
    return undefined as T;
}

export const api = {
    get: <T>(path: string, signal?: AbortSignal) => request<T>("GET", path, { signal }),
    post: <T>(path: string, body?: unknown, signal?: AbortSignal) => request<T>("POST", path, { body, signal }),
    postForm: <T>(path: string, form: FormData, signal?: AbortSignal) => request<T>("POST", path, { raw: form, signal }),
    del: <T>(path: string) => request<T>("DELETE", path),
};
