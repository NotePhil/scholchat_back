package cmr.notep.interfaces.api;

import cmr.notep.interfaces.dto.ParticipationExerciseRequestDTO;
import cmr.notep.interfaces.dto.ParticipationExerciseResponseDTO;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RequestMapping("/participations-exercises")
public interface ParticipationExerciseApi {

    @PostMapping(
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.CREATED)
    ParticipationExerciseResponseDTO participerAExercise(@RequestBody ParticipationExerciseRequestDTO participation);

    @PutMapping(
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    ParticipationExerciseResponseDTO mettreAJourParticipation(@RequestBody ParticipationExerciseRequestDTO participation);

    @GetMapping(
            path = "/utilisateur/{utilisateurId}",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    List<ParticipationExerciseResponseDTO> obtenirParticipationsParUtilisateur(@PathVariable String utilisateurId);

    @GetMapping(
            path = "/exercise/{exerciseProgrammerId}",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    List<ParticipationExerciseResponseDTO> obtenirParticipationsParExercise(@PathVariable String exerciseProgrammerId);

    /**
     * Notation directe (évaluation faite sur papier, sans questions en ligne) : tous les élèves des classes de
     * l'exercice programmé, avec leur note / appréciation si déjà saisies (etatSoumission null = pas encore noté
     * et aucune copie en ligne).
     */
    @GetMapping(
            path = "/exercise/{exerciseProgrammerId}/notation-directe",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    List<ParticipationExerciseResponseDTO> obtenirGrilleNotationDirecte(@PathVariable String exerciseProgrammerId);

    /** Le professeur saisit (ou corrige) la note et l'appréciation d'un élève, sans copie en ligne. */
    @PutMapping(
            path = "/notation-directe",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    ParticipationExerciseResponseDTO noterDirectement(@RequestBody ParticipationExerciseRequestDTO participation);

    @GetMapping(
            path = "/exercise/{exerciseProgrammerId}/en-attente-correction",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    List<ParticipationExerciseResponseDTO> obtenirParticipationsEnAttenteCorrection(@PathVariable String exerciseProgrammerId);

    @GetMapping(
            path = "/professeur/{professeurId}/a-corriger",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    List<ParticipationExerciseResponseDTO> obtenirToutesParticipationsACorriger(@PathVariable String professeurId);

    @DeleteMapping(
            path = "/utilisateur/{utilisateurId}/exercise/{exerciseProgrammerId}",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void supprimerParticipation(
            @PathVariable String utilisateurId,
            @PathVariable String exerciseProgrammerId
    );

    /**
     * L'élève (ou le parent d'un mineur) n'ayant pas encore soumis accepte la mise à jour d'un exercice
     * programmé modifié par le professeur ; sa participation bascule sur le nouvel instantané.
     */
    @PostMapping(
            path = "/{exerciseProgrammerId}/accepter-mise-a-jour",
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    @ResponseStatus(HttpStatus.OK)
    ParticipationExerciseResponseDTO accepterMiseAJourExercise(
            @PathVariable String exerciseProgrammerId,
            @RequestParam(required = false) String utilisateurId
    );
}