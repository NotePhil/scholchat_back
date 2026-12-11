package cmr.notep.interfaces.dto;

import cmr.notep.modele.EtatExercise;
import cmr.notep.modele.ListeNiveau;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Mise à jour complète d'un exercice de base (métadonnées, matières et questions) en une seule transaction.
 * Les programmations existantes et les copies déjà soumises sont isolées sur leur instantané figé.
 * Si {@code notifierEleves} est vrai, les élèves n'ayant pas encore soumis une programmation active sont
 * notifiés et peuvent cliquer « Accepter et actualiser » pour recevoir les nouvelles questions.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExerciseCompleteUpdateDTO {
    private String nom;
    private String description;
    private ListeNiveau niveau;
    private String restriction;
    private EtatExercise etat;
    private List<String> matiereIds;
    private List<QuestionReponseRequestDTO> questions;
    /** Si vrai, propose la mise à jour aux élèves n'ayant pas encore soumis les programmations en cours. */
    private Boolean notifierEleves;
}
