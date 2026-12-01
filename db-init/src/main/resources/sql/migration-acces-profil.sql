-- Profil sous lequel un compte demande / obtient l'accès à une classe (ELEVE, PARENT, PROFESSEUR).
-- Un compte peut porter plusieurs profils : le rôle dans une classe est celui de la demande, pas le type
-- global du compte. NULL = accès antérieur (on retombe sur le type global du compte).
ALTER TABLE ressources.acceder ADD COLUMN IF NOT EXISTS profil VARCHAR(20);
ALTER TABLE ressources.demandes_acces ADD COLUMN IF NOT EXISTS profil VARCHAR(20);

-- Reprise de l'existant : une demande faite au titre de parent a le profil PARENT.
UPDATE ressources.demandes_acces SET profil = 'PARENT' WHERE profil IS NULL AND est_parent = TRUE;
