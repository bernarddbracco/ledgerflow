ALTER TABLE public.reference_index_observations
    DROP CONSTRAINT uk_reference_index_observations_date,
    ADD COLUMN origin varchar(16) NOT NULL DEFAULT 'LEGACY',
    ADD COLUMN user_id uuid REFERENCES public.app_users(id),
    ADD COLUMN updated_at timestamptz;

UPDATE public.reference_index_observations SET updated_at = created_at;

ALTER TABLE public.reference_index_observations
    ALTER COLUMN origin DROP DEFAULT,
    ALTER COLUMN updated_at SET NOT NULL,
    ADD CONSTRAINT ck_reference_observation_origin
        CHECK (origin IN ('MANUAL', 'IMPORTED', 'LEGACY')),
    ADD CONSTRAINT ck_reference_observation_owner
        CHECK ((origin = 'MANUAL' AND user_id IS NOT NULL)
            OR (origin IN ('IMPORTED', 'LEGACY') AND user_id IS NULL));

CREATE UNIQUE INDEX uk_reference_observation_manual
    ON public.reference_index_observations(index_id, user_id, reference_date)
    WHERE origin = 'MANUAL';
CREATE UNIQUE INDEX uk_reference_observation_imported
    ON public.reference_index_observations(index_id, reference_date)
    WHERE origin = 'IMPORTED';
