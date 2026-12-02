CREATE TABLE installation_flags (
    name varchar(50) PRIMARY KEY
);

CREATE TABLE users (
    id uuid PRIMARY KEY,
    first_name varchar(60) NOT NULL,
    last_name varchar(60) NOT NULL,
    username varchar(30) NOT NULL CHECK (char_length(username) >= 2),
    email varchar(254) NOT NULL,
    phone_number varchar(40) NOT NULL DEFAULT '',
    password_hash varchar(100),
    status varchar(12) NOT NULL CHECK (status IN ('active', 'inactive', 'invited', 'suspended')),
    role varchar(12) NOT NULL CHECK (role IN ('superadmin', 'admin', 'manager', 'cashier')),
    verified_at timestamptz,
    verification_required boolean NOT NULL DEFAULT false,
    deleted_at timestamptz,
    auth_version bigint NOT NULL DEFAULT 0 CHECK (auth_version >= 0),
    demo boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CHECK (deleted_at IS NULL OR (status = 'inactive' AND password_hash IS NULL))
);
CREATE UNIQUE INDEX users_email_unique ON users (lower(email));
CREATE UNIQUE INDEX users_username_unique ON users (lower(username));
CREATE INDEX users_directory_order ON users (username, id) WHERE deleted_at IS NULL;
CREATE INDEX active_superadmins ON users (id)
    WHERE role = 'superadmin' AND status = 'active' AND deleted_at IS NULL AND password_hash IS NOT NULL
        AND (NOT verification_required OR verified_at IS NOT NULL);

CREATE TABLE user_settings (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    section varchar(16) NOT NULL CHECK (section IN ('profile', 'account', 'appearance', 'notifications', 'display')),
    preferences jsonb NOT NULL CHECK (jsonb_typeof(preferences) = 'object'),
    PRIMARY KEY (user_id, section),
    CHECK (section <> 'notifications' OR preferences @> '{"security_emails":true}')
);

CREATE SEQUENCE task_number AS bigint MINVALUE 1001 MAXVALUE 9999999999 START 1001;
CREATE TABLE tasks (
    id varchar(15) PRIMARY KEY CHECK (id ~ '^TASK-[1-9][0-9]{0,9}$'),
    title varchar(250) NOT NULL CHECK (length(btrim(title)) > 0),
    status varchar(16) NOT NULL CHECK (status IN ('backlog', 'todo', 'in progress', 'done', 'canceled')),
    label varchar(16) NOT NULL CHECK (label IN ('bug', 'feature', 'documentation')),
    priority varchar(8) NOT NULL CHECK (priority IN ('low', 'medium', 'high', 'critical')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    demo boolean NOT NULL DEFAULT false
);

CREATE TABLE auth_challenges (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose varchar(16) NOT NULL CHECK (purpose IN ('verify_email', 'reset_password')),
    token_digest varchar(64) NOT NULL,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > issued_at),
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    consumed_at timestamptz,
    PRIMARY KEY (user_id, purpose)
);

CREATE TABLE invitations (
    user_id uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    token_digest varchar(64) NOT NULL,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at > issued_at),
    consumed_at timestamptz
);
CREATE UNIQUE INDEX auth_challenges_digest ON auth_challenges(purpose, token_digest);
CREATE UNIQUE INDEX invitations_digest ON invitations(token_digest);

CREATE TABLE auth_rate_limits (
    bucket varchar(100) PRIMARY KEY,
    attempts integer NOT NULL CHECK (attempts > 0),
    expires_at timestamptz NOT NULL
);
CREATE INDEX auth_rate_limits_expiration ON auth_rate_limits(expires_at);

CREATE TABLE spring_session (
    primary_id char(36) PRIMARY KEY,
    session_id char(36) NOT NULL UNIQUE,
    creation_time bigint NOT NULL,
    last_access_time bigint NOT NULL,
    max_inactive_interval integer NOT NULL,
    expiry_time bigint NOT NULL,
    principal_name varchar(100)
);
CREATE INDEX spring_session_expiry_idx ON spring_session(expiry_time);
CREATE INDEX spring_session_principal_idx ON spring_session(principal_name);
CREATE TABLE spring_session_attributes (
    session_primary_id char(36) NOT NULL REFERENCES spring_session(primary_id) ON DELETE CASCADE,
    attribute_name varchar(200) NOT NULL,
    attribute_bytes bytea NOT NULL,
    PRIMARY KEY (session_primary_id, attribute_name)
);

CREATE TABLE conversations (
    id uuid PRIMARY KEY,
    direct_key varchar(73) UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE conversation_members (
    conversation_id uuid NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES users(id),
    PRIMARY KEY (conversation_id, user_id)
);
CREATE INDEX conversation_members_user_idx ON conversation_members(user_id, conversation_id);
CREATE TABLE messages (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conversation_id uuid NOT NULL,
    sender_id uuid NOT NULL,
    content varchar(4000) NOT NULL CHECK (length(btrim(content)) > 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (conversation_id, sender_id) REFERENCES conversation_members(conversation_id, user_id)
);
CREATE INDEX messages_history_idx ON messages(conversation_id, id DESC);

CREATE TABLE integrations (
    id varchar(32) PRIMARY KEY,
    name varchar(60) NOT NULL UNIQUE,
    description varchar(250) NOT NULL
);
CREATE TABLE user_integrations (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    integration_id varchar(32) NOT NULL REFERENCES integrations(id),
    enabled boolean NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, integration_id)
);

CREATE TABLE sales_transactions (
    id uuid PRIMARY KEY,
    customer_name varchar(120) NOT NULL,
    customer_email varchar(254) NOT NULL,
    amount numeric(14,2) NOT NULL CHECK (amount >= 0),
    sold_at timestamptz NOT NULL,
    demo boolean NOT NULL DEFAULT false
);
CREATE INDEX sales_transactions_range ON sales_transactions(demo, sold_at);

CREATE TABLE subscriptions (
    id uuid PRIMARY KEY,
    started_at timestamptz NOT NULL,
    ended_at timestamptz CHECK (ended_at >= started_at),
    demo boolean NOT NULL DEFAULT false
);
CREATE INDEX subscriptions_range ON subscriptions(demo, started_at);

CREATE TABLE analytics_daily (
    day date NOT NULL,
    referrer varchar(100) NOT NULL,
    device varchar(40) NOT NULL,
    clicks integer NOT NULL CHECK (clicks >= 0),
    visitors integer NOT NULL CHECK (visitors >= 0),
    sessions integer NOT NULL CHECK (sessions >= 0),
    bounces integer NOT NULL CHECK (bounces BETWEEN 0 AND sessions),
    duration_seconds bigint NOT NULL CHECK (duration_seconds >= 0),
    demo boolean NOT NULL DEFAULT false,
    PRIMARY KEY (day, referrer, device, demo)
);

CREATE TABLE audit_logs (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id uuid REFERENCES users(id),
    action varchar(50) NOT NULL,
    target_type varchar(32) NOT NULL,
    target_id varchar(120),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    outcome varchar(12) NOT NULL CHECK (outcome IN ('success', 'failure')),
    request_id uuid NOT NULL
);
CREATE INDEX audit_actor_time ON audit_logs(actor_id, occurred_at DESC);
