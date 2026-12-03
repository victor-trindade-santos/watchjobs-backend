-- V26: marcador de vaga favorita (Boolean), terceiro tipo de dado da entidade SavedJob no AV2
ALTER TABLE core.saved_job ADD COLUMN favorite boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN core.saved_job.favorite IS 'Vaga marcada como favorita pelo usuário.';
