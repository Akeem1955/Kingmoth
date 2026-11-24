CREATE TABLE accounts (
    id                    UUID PRIMARY KEY,
    username              TEXT NOT NULL,
    username_lower        TEXT NOT NULL UNIQUE,
    password_hash         TEXT NOT NULL,
    time_zone             TEXT NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL,
    deletion_scheduled_at TIMESTAMPTZ
);

CREATE TABLE refresh_tokens (
    token_hash  TEXT PRIMARY KEY,
    account_id  UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked     BOOLEAN NOT NULL DEFAULT FALSE
);

-- Access tokens carry this number; bumping it signs the account out on every device.
CREATE TABLE token_generations (
    account_id  UUID PRIMARY KEY REFERENCES accounts (id) ON DELETE CASCADE,
    generation  INTEGER NOT NULL
);

CREATE TABLE rep_records (
    record_id    TEXT PRIMARY KEY,
    account_id   UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    exercise     TEXT NOT NULL,
    ts           TIMESTAMPTZ NOT NULL,
    accepted_at  TIMESTAMPTZ NOT NULL,
    duel_id      TEXT,
    verified     BOOLEAN NOT NULL
);
CREATE INDEX rep_records_account_ts ON rep_records (account_id, ts);

CREATE TABLE run_records (
    record_id       TEXT PRIMARY KEY,
    account_id      UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    start_ts        TIMESTAMPTZ NOT NULL,
    end_ts          TIMESTAMPTZ NOT NULL,
    steps           BIGINT,
    route           JSONB NOT NULL,
    distance_m      BIGINT NOT NULL,
    verified        BOOLEAN NOT NULL,
    reason          TEXT,
    accepted_at     TIMESTAMPTZ NOT NULL
);
CREATE INDEX run_records_account_ts ON run_records (account_id, start_ts);

CREATE TABLE hydration_entries (
    record_id    TEXT PRIMARY KEY,
    account_id   UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    ts           TIMESTAMPTZ NOT NULL,
    ml           INTEGER NOT NULL CHECK (ml > 0),
    source       TEXT NOT NULL,
    external_id  TEXT,
    UNIQUE (account_id, external_id)
);

CREATE TABLE food_log_entries (
    record_id   TEXT PRIMARY KEY,
    account_id  UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    ts          TIMESTAMPTZ NOT NULL,
    meal        TEXT NOT NULL,
    name        TEXT NOT NULL,
    grams       INTEGER NOT NULL CHECK (grams >= 0),
    kcal        INTEGER NOT NULL CHECK (kcal >= 0),
    protein_g   INTEGER NOT NULL CHECK (protein_g >= 0),
    carbs_g     INTEGER NOT NULL CHECK (carbs_g >= 0),
    fat_g       INTEGER NOT NULL CHECK (fat_g >= 0),
    source      TEXT NOT NULL
);

CREATE TABLE goals (
    account_id    UUID PRIMARY KEY REFERENCES accounts (id) ON DELETE CASCADE,
    hydration_ml  INTEGER NOT NULL,
    kcal          INTEGER,
    protein_g     INTEGER,
    carbs_g       INTEGER,
    fat_g         INTEGER
);

CREATE TABLE ratings (
    account_id  UUID PRIMARY KEY REFERENCES accounts (id) ON DELETE CASCADE,
    rating      INTEGER NOT NULL CHECK (rating >= 0),
    reached_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX ratings_order ON ratings (rating DESC, reached_at ASC);

CREATE TABLE matches (
    id          UUID PRIMARY KEY,
    kind        TEXT NOT NULL,
    player_a    UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    player_b    UUID NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    winner      UUID,
    by_forfeit  BOOLEAN NOT NULL,
    ended_at    TIMESTAMPTZ NOT NULL
);
