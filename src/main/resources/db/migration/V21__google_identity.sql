-- V21: login com a conta Google. Conta criada pelo Google não tem senha nem data de nascimento (o assistente de perfil
-- pede a data depois), e as identidades externas ficam em core.user_identity.

ALTER TABLE core.users ALTER COLUMN "password" DROP NOT NULL;
ALTER TABLE core.users ALTER COLUMN birth_date DROP NOT NULL;

CREATE TABLE core.user_identity (
    user_identity_id bigint GENERATED ALWAYS AS IDENTITY,
    users_id int4 NOT NULL,
    provider varchar(20) NOT NULL,
    provider_subject varchar(255) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT user_identity_pkey PRIMARY KEY (user_identity_id),
    CONSTRAINT user_identity_provider_subject_key UNIQUE (provider, provider_subject),
    CONSTRAINT user_identity_user_provider_key UNIQUE (users_id, provider),
    CONSTRAINT user_identity_provider_check CHECK (provider IN ('GOOGLE')),
    CONSTRAINT fk_user_identity_users_id FOREIGN KEY (users_id) REFERENCES core.users (users_id) ON DELETE CASCADE
);

COMMENT ON COLUMN core.users."password" IS 'Hash BCrypt da senha. Vazio nas contas criadas só pelo Google, até a pessoa definir uma senha. Nunca a senha.';
COMMENT ON COLUMN core.users.birth_date IS 'Data de nascimento. Vazia nas contas criadas pelo Google até o assistente de perfil pedir.';
COMMENT ON TABLE core.user_identity IS 'Contas externas (hoje só Google) ligadas a um usuário. Uma por provedor e usuário; o identificador do provedor é único.';
COMMENT ON COLUMN core.user_identity.user_identity_id IS 'Número que identifica a ligação. Gerado automaticamente.';
COMMENT ON COLUMN core.user_identity.users_id IS 'Usuário dono da identidade. Apagar o usuário apaga a ligação.';
COMMENT ON COLUMN core.user_identity.provider IS 'Provedor da conta externa. Hoje só GOOGLE.';
COMMENT ON COLUMN core.user_identity.provider_subject IS 'Identificador estável da pessoa no provedor (o "sub" do ID token do Google).';
COMMENT ON COLUMN core.user_identity.created_at IS 'Data e hora em que a conta externa foi ligada ao usuário.';

-- Permissões do usuário da API (sem DDL). Só se o papel existir (no CI ele não existe).
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'watchjobs_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON core.user_identity TO watchjobs_app;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA core TO watchjobs_app;
    END IF;
END
$grants$;
