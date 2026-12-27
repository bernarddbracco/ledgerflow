-- LedgerFlow initial PostgreSQL schema, based on the verified Neon schema export.
-- Redundant PostgreSQL 18 named NOT NULL constraints were removed for PG17+ compatibility.
CREATE TABLE public.app_users (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	"name" varchar(150) NOT NULL,
	picture_url varchar(2048) NULL,

	CONSTRAINT app_users_pkey PRIMARY KEY (id)
);

CREATE TABLE public.investment_instruments (
	id uuid NOT NULL,
	asset_class varchar(30) NOT NULL,
	code varchar(40) NOT NULL,
	created_at timestamptz(6) NOT NULL,
	currency varchar(3) NOT NULL,
	exchange varchar(30) NULL,
	isin varchar(12) NULL,
	issuer varchar(150) NULL,
	maturity_date date NULL,
	"name" varchar(150) NOT NULL,
	normalized_code varchar(40) NOT NULL,
	status varchar(20) NOT NULL,
	updated_at timestamptz(6) NOT NULL,
	CONSTRAINT investment_instruments_asset_class_check CHECK (((asset_class)::text = ANY ((ARRAY['FIXED_INCOME'::character varying, 'EQUITY'::character varying, 'INVESTMENT_FUND'::character varying, 'ETF'::character varying, 'REAL_ESTATE_FUND'::character varying, 'CASH'::character varying, 'OTHER'::character varying])::text[]))),

	CONSTRAINT investment_instruments_pkey PRIMARY KEY (id),
	CONSTRAINT investment_instruments_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying])::text[]))),

	CONSTRAINT uk_instruments_isin UNIQUE (isin),
	CONSTRAINT uk_instruments_normalized_code UNIQUE (normalized_code)
);

CREATE TABLE public.outbox_events (
	id uuid NOT NULL,
	aggregate_id varchar(100) NOT NULL,
	aggregate_type varchar(100) NOT NULL,
	attempts integer NOT NULL,
	event_type varchar(150) NOT NULL,
	last_error varchar(1000) NULL,
	next_attempt_at timestamptz(6) NOT NULL,
	occurred_at timestamptz(6) NOT NULL,
	payload text NOT NULL,
	published_at timestamptz(6) NULL,
	schema_version integer NOT NULL,

	CONSTRAINT outbox_events_pkey PRIMARY KEY (id),

);

CREATE TABLE public.processed_domain_events (
	id uuid NOT NULL,
	aggregate_id varchar(100) NOT NULL,
	event_type varchar(150) NOT NULL,
	payload text NOT NULL,
	processed_at timestamptz(6) NOT NULL,

	CONSTRAINT processed_domain_events_pkey PRIMARY KEY (id),

);

CREATE TABLE public.spring_session (
	primary_id character(36) NOT NULL,
	session_id character(36) NOT NULL,
	creation_time bigint NOT NULL,
	last_access_time bigint NOT NULL,
	max_inactive_interval integer NOT NULL,
	expiry_time bigint NOT NULL,
	principal_name varchar(100) NULL,

	CONSTRAINT spring_session_pk PRIMARY KEY (primary_id),

);
CREATE UNIQUE INDEX spring_session_ix1 ON public.spring_session USING btree (session_id);
CREATE INDEX spring_session_ix2 ON public.spring_session USING btree (expiry_time);
CREATE INDEX spring_session_ix3 ON public.spring_session USING btree (principal_name);

CREATE TABLE public.accounts (
	id uuid NOT NULL,
	account_holder varchar(150) NOT NULL,
	account_number varchar(50) NOT NULL,
	balance numeric(19, 2) NOT NULL,
	created_at timestamptz(6) NOT NULL,
	owner_id uuid NOT NULL,

	CONSTRAINT accounts_pkey PRIMARY KEY (id),
	CONSTRAINT uk_accounts_owner_account_number UNIQUE (owner_id, account_number),
	CONSTRAINT fk_accounts_owner FOREIGN KEY (owner_id) REFERENCES public.app_users(id)
);

CREATE TABLE public.instrument_prices (
	id uuid NOT NULL,
	currency varchar(3) NOT NULL,
	effective_at timestamptz(6) NOT NULL,
	manual_reason varchar(500) NULL,
	methodology varchar(100) NULL,
	observed_at timestamptz(6) NULL,
	origin varchar(24) NULL,
	price numeric(24, 8) NOT NULL,
	price_type varchar(24) NULL,
	provider_reference varchar(120) NULL,
	recorded_at timestamptz(6) NOT NULL,
	"source" varchar(40) NOT NULL,
	instrument_id uuid NOT NULL,

	CONSTRAINT instrument_prices_origin_check CHECK (((origin)::text = ANY ((ARRAY['MANUAL'::character varying, 'OFFICIAL_PROVIDER'::character varying, 'LICENSED_PROVIDER'::character varying, 'CALCULATED'::character varying])::text[]))),
	CONSTRAINT instrument_prices_pkey PRIMARY KEY (id),

	CONSTRAINT instrument_prices_price_type_check CHECK (((price_type)::text = ANY ((ARRAY['MANUAL'::character varying, 'CLOSE'::character varying, 'NAV'::character varying, 'INDICATIVE'::character varying, 'BID'::character varying, 'ASK'::character varying, 'MARK_TO_MARKET'::character varying, 'MODEL'::character varying])::text[]))),

	CONSTRAINT uk_instrument_prices_source_effective UNIQUE (instrument_id, source, effective_at),
	CONSTRAINT fk5c8m5ddkwn7r5riy3d1p0cm00 FOREIGN KEY (instrument_id) REFERENCES public.investment_instruments(id)
);
CREATE INDEX idx_instrument_prices_instrument_effective ON public.instrument_prices USING btree (instrument_id, effective_at);

CREATE TABLE public.investors (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	document_number varchar(14) NULL,
	email varchar(254) NULL,
	"name" varchar(150) NOT NULL,
	normalized_name varchar(150) NOT NULL,
	phone varchar(30) NULL,
	status varchar(20) NOT NULL,
	"type" varchar(20) NOT NULL,
	updated_at timestamptz(6) NOT NULL,
	owner_id uuid NOT NULL,

	CONSTRAINT investors_pkey PRIMARY KEY (id),
	CONSTRAINT investors_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'ARCHIVED'::character varying])::text[]))),

	CONSTRAINT investors_type_check CHECK (((type)::text = ANY ((ARRAY['INDIVIDUAL'::character varying, 'INSTITUTIONAL'::character varying])::text[]))),

	CONSTRAINT uk_investors_owner_document UNIQUE (owner_id, document_number),
	CONSTRAINT uk_investors_owner_normalized_name UNIQUE (owner_id, normalized_name),
	CONSTRAINT fkg15mqfevdnknyw0wso7t6sd9a FOREIGN KEY (owner_id) REFERENCES public.app_users(id)
);

CREATE TABLE public.local_credentials (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	email varchar(320) NOT NULL,
	email_verified boolean NOT NULL,
	password_hash varchar(255) NOT NULL,
	updated_at timestamptz(6) NOT NULL,
	user_id uuid NOT NULL,

	CONSTRAINT local_credentials_pkey PRIMARY KEY (id),

	CONSTRAINT uk6l6hv1qpew66jrke9443g8x4y UNIQUE (user_id),
	CONSTRAINT uk_local_credentials_email UNIQUE (email),
	CONSTRAINT fk1ic1g7awbtjara9kuilgxm5tv FOREIGN KEY (user_id) REFERENCES public.app_users(id)
);
CREATE INDEX idx_local_credentials_user ON public.local_credentials USING btree (user_id);

CREATE TABLE public.password_reset_tokens (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	expires_at timestamptz(6) NOT NULL,
	token_hash varchar(64) NOT NULL,
	used_at timestamptz(6) NULL,
	credential_id uuid NOT NULL,

	CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id),

	CONSTRAINT uk_password_reset_token_hash UNIQUE (token_hash),
	CONSTRAINT fk2hqm800qa94qduuehlmayxjl7 FOREIGN KEY (credential_id) REFERENCES public.local_credentials(id)
);
CREATE INDEX idx_password_reset_credential ON public.password_reset_tokens USING btree (credential_id);

CREATE TABLE public.portfolios (
	id uuid NOT NULL,
	base_currency varchar(3) NOT NULL,
	created_at timestamptz(6) NOT NULL,
	description varchar(500) NULL,
	"name" varchar(120) NOT NULL,
	normalized_name varchar(120) NOT NULL,
	status varchar(20) NOT NULL,
	updated_at timestamptz(6) NOT NULL,
	investor_id uuid NULL,
	owner_id uuid NOT NULL,

	CONSTRAINT portfolios_pkey PRIMARY KEY (id),
	CONSTRAINT portfolios_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'ARCHIVED'::character varying])::text[]))),

	CONSTRAINT uk_portfolios_owner_name UNIQUE (owner_id, normalized_name),
	CONSTRAINT fk5yrx0i52uqolfp6d3p7vy0l0e FOREIGN KEY (investor_id) REFERENCES public.investors(id),
	CONSTRAINT fka6ds1h99fa9lam59k6tjslwx6 FOREIGN KEY (owner_id) REFERENCES public.app_users(id)
);

CREATE TABLE public.spring_session_attributes (
	session_primary_id character(36) NOT NULL,
	attribute_name varchar(200) NOT NULL,
	attribute_bytes bytea NOT NULL,

	CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),

	CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id) REFERENCES public.spring_session(primary_id) ON DELETE CASCADE
);

CREATE TABLE public.transfers (
	id uuid NOT NULL,
	amount numeric(19, 2) NOT NULL,
	created_at timestamptz(6) NOT NULL,
	destination_account_id uuid NOT NULL,
	source_account_id uuid NOT NULL,
	owner_id uuid NOT NULL,
	idempotency_key varchar(128) NULL,
	request_fingerprint varchar(64) NULL,

	CONSTRAINT transfers_pkey PRIMARY KEY (id),

	CONSTRAINT uk_transfer_owner_idempotency_key UNIQUE (owner_id, idempotency_key),
	CONSTRAINT fk_transfers_owner FOREIGN KEY (owner_id) REFERENCES public.app_users(id),
	CONSTRAINT fkneausbf0oy1byr7t2hr5e304 FOREIGN KEY (destination_account_id) REFERENCES public.accounts(id),
	CONSTRAINT fkpttkwq7cethrkhmoi8fj0q008 FOREIGN KEY (source_account_id) REFERENCES public.accounts(id)
);

CREATE TABLE public.user_identities (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	email varchar(320) NOT NULL,
	email_verified boolean NOT NULL,
	issuer varchar(255) NOT NULL,
	provider varchar(30) NOT NULL,
	subject varchar(255) NOT NULL,
	user_id uuid NOT NULL,
	CONSTRAINT uk_user_identity_provider_subject UNIQUE (provider, issuer, subject),

	CONSTRAINT user_identities_pkey PRIMARY KEY (id),

	CONSTRAINT fka8us8ftyv1vwhfw8uvnk58qq7 FOREIGN KEY (user_id) REFERENCES public.app_users(id)
);
CREATE INDEX idx_user_identity_user ON public.user_identities USING btree (user_id);

CREATE TABLE public.email_verifications (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	expires_at timestamptz(6) NOT NULL,
	token_hash varchar(64) NOT NULL,
	used_at timestamptz(6) NULL,
	credential_id uuid NOT NULL,

	CONSTRAINT email_verifications_pkey PRIMARY KEY (id),

	CONSTRAINT uk_email_verification_token_hash UNIQUE (token_hash),
	CONSTRAINT fk1x4h52p5u5jrvvg18vl3bipln FOREIGN KEY (credential_id) REFERENCES public.local_credentials(id)
);
CREATE INDEX idx_email_verification_credential ON public.email_verifications USING btree (credential_id);

CREATE TABLE public.investment_transactions (
	id uuid NOT NULL,
	created_at timestamptz(6) NOT NULL,
	currency varchar(3) NOT NULL,
	fees numeric(24, 8) NOT NULL,
	gross_amount numeric(24, 8) NOT NULL,
	idempotency_key varchar(128) NOT NULL,
	net_amount numeric(24, 8) NOT NULL,
	quantity numeric(24, 8) NOT NULL,
	request_fingerprint varchar(64) NOT NULL,
	settlement_date date NOT NULL,
	side varchar(10) NOT NULL,
	status varchar(20) NOT NULL,
	trade_date date NOT NULL,
	unit_price numeric(24, 8) NOT NULL,
	instrument_id uuid NOT NULL,
	owner_id uuid NOT NULL,
	portfolio_id uuid NOT NULL,

	CONSTRAINT investment_transactions_pkey PRIMARY KEY (id),

	CONSTRAINT investment_transactions_side_check CHECK (((side)::text = ANY ((ARRAY['BUY'::character varying, 'SELL'::character varying])::text[]))),

	CONSTRAINT investment_transactions_status_check CHECK (((status)::text = ANY ((ARRAY['CONFIRMED'::character varying, 'CANCELLED'::character varying])::text[]))),

	CONSTRAINT uk_investment_transactions_owner_idempotency_key UNIQUE (owner_id, idempotency_key),
	CONSTRAINT fka1kqc21npp7fhkidxq324e4bt FOREIGN KEY (instrument_id) REFERENCES public.investment_instruments(id),
	CONSTRAINT fkg7vtssjv2jwt0a675nc0k9d92 FOREIGN KEY (portfolio_id) REFERENCES public.portfolios(id),
	CONSTRAINT fkju7joux7foflrhp265dr5l0fj FOREIGN KEY (owner_id) REFERENCES public.app_users(id)
);
CREATE INDEX idx_investment_transactions_portfolio_instrument ON public.investment_transactions USING btree (portfolio_id, instrument_id, trade_date);

CREATE TABLE public.portfolio_positions (
	id uuid NOT NULL,
	average_cost numeric(24, 8) NOT NULL,
	cost_basis numeric(24, 8) NOT NULL,
	created_at timestamptz(6) NOT NULL,
	currency varchar(3) NOT NULL,
	last_event_at timestamptz(6) NOT NULL,
	last_event_id uuid NOT NULL,
	last_price_event_at timestamptz(6) NULL,
	last_price_event_id uuid NULL,
	market_price numeric(24, 8) NULL,
	market_value numeric(24, 8) NULL,
	price_at timestamptz(6) NULL,
	quantity numeric(24, 8) NOT NULL,
	realized_pnl numeric(24, 8) NOT NULL,
	unrealized_pnl numeric(24, 8) NULL,
	updated_at timestamptz(6) NOT NULL,
	instrument_id uuid NOT NULL,
	portfolio_id uuid NOT NULL,

	CONSTRAINT portfolio_positions_pkey PRIMARY KEY (id),

	CONSTRAINT uk_portfolio_positions_portfolio_instrument UNIQUE (portfolio_id, instrument_id),
	CONSTRAINT fk9deds4ur29fyfke4fvnrmt0e1 FOREIGN KEY (instrument_id) REFERENCES public.investment_instruments(id),
	CONSTRAINT fkjaiaieo24ssj1ulgnp7bowc46 FOREIGN KEY (portfolio_id) REFERENCES public.portfolios(id)
);
