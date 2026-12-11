SET search_path TO ressources;

-- Exercices : distinguer les exercices de base (bibliothèque du professeur) des instantanés figés créés
-- pour les exercices programmés afin que la modification d'un exercice de base n'impacte plus les
-- programmations existantes ni les copies déjà soumises.
ALTER TABLE exercises ADD COLUMN IF NOT EXISTS est_snapshot BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE exercises ADD COLUMN IF NOT EXISTS parent_exercise_id VARCHAR(255);
ALTER TABLE exercises ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 1;

-- Exercices programmés : référence vers l'exercice de base, éventuel nouvel instantané proposé aux élèves
-- n'ayant pas encore soumis, et date de dernière mise à jour.
ALTER TABLE exercises_programmer ADD COLUMN IF NOT EXISTS base_exercise_id VARCHAR(255);
ALTER TABLE exercises_programmer ADD COLUMN IF NOT EXISTS pending_exercise_id VARCHAR(255);
ALTER TABLE exercises_programmer ADD COLUMN IF NOT EXISTS date_derniere_modification TIMESTAMP;

-- Initialiser base_exercise_id pour les lignes existantes afin de préserver la traçabilité.
UPDATE exercises_programmer SET base_exercise_id = source_exercise_id WHERE base_exercise_id IS NULL;

-- Participations : instantané précis sur lequel l'élève travaille ou a soumis sa copie.
ALTER TABLE participer_exo ADD COLUMN IF NOT EXISTS exercise_snapshot_id VARCHAR(255);
