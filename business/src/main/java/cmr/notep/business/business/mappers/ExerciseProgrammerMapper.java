package cmr.notep.business.business.mappers;

import cmr.notep.interfaces.dto.*;
import cmr.notep.interfaces.modeles.ExerciseProgrammer;
import cmr.notep.modele.EtatExercise;
import cmr.notep.ressourcesjpa.dao.ExerciseEntity;
import cmr.notep.ressourcesjpa.dao.ExerciseProgrammerEntity;
import cmr.notep.ressourcesjpa.dao.ParticiperExoEntity;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static cmr.notep.business.config.BusinessConfig.dozerMapperBean;

@Component
public class ExerciseProgrammerMapper {

    public ExerciseProgrammer toModel(ExerciseProgrammerRequestDTO requestDTO) {
        ExerciseProgrammer exerciseProgrammer = new ExerciseProgrammer();
        exerciseProgrammer.setExerciseId(requestDTO.getExerciseId());
        exerciseProgrammer.setProgrammeParId(requestDTO.getProgrammeParId());
        exerciseProgrammer.setTypeAssignation(requestDTO.getTypeAssignation() != null
            ? requestDTO.getTypeAssignation()
            : cmr.notep.modele.TypeAssignation.EXERCICE);
        exerciseProgrammer.setDateExoPrevue(requestDTO.getDateExoPrevue());
        exerciseProgrammer.setDateDebutExoEffectif(requestDTO.getDateDebutExoEffectif());
        exerciseProgrammer.setDateFinExoEffectif(requestDTO.getDateFinExoEffectif());
        exerciseProgrammer.setEtat(requestDTO.getEtat() != null ? requestDTO.getEtat() : EtatExercise.BROUILLON);
        if (requestDTO.getClasseIds() != null && !requestDTO.getClasseIds().isEmpty()) {
            exerciseProgrammer.setClasseIds(requestDTO.getClasseIds());
        }
        if (requestDTO.getCoursIds() != null && !requestDTO.getCoursIds().isEmpty()) {
            exerciseProgrammer.setCoursIds(requestDTO.getCoursIds());
        }
        if (requestDTO.getCoursId() != null && !requestDTO.getCoursId().isBlank()) {
            exerciseProgrammer.setCoursId(requestDTO.getCoursId().trim());
        }
        if (requestDTO.getCoursParClasse() != null && !requestDTO.getCoursParClasse().isEmpty()) {
            java.util.Map<String, String> parClasse = new java.util.LinkedHashMap<>();
            requestDTO.getCoursParClasse().forEach((classeId, coursId) -> {
                if (classeId != null && !classeId.isBlank()) {
                    parClasse.put(classeId.trim(), coursId == null || coursId.isBlank() ? null : coursId.trim());
                }
            });
            exerciseProgrammer.setCoursParClasse(parClasse);
        }
        return exerciseProgrammer;
    }

    /**
     * Ajoute à classeIds les classes citées dans coursParClasse (pour que le contrôle d'accès « professeur de la
     * classe » et la diffusion portent aussi sur elles).
     */
    public static void normaliserClasses(ExerciseProgrammerRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getCoursParClasse() == null || requestDTO.getCoursParClasse().isEmpty()) {
            return;
        }
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (requestDTO.getClasseIds() != null) {
            requestDTO.getClasseIds().stream().filter(id -> id != null && !id.isBlank()).map(String::trim).forEach(ids::add);
        }
        requestDTO.getCoursParClasse().keySet().stream().filter(id -> id != null && !id.isBlank()).map(String::trim)
                .forEach(ids::add);
        requestDTO.setClasseIds(new ArrayList<>(ids));
    }
    private ParticipationExerciseResponseDTO mapParticipationToDTO(ParticiperExoEntity participation) {
        return ParticipationExerciseResponseDTO.builder()
                .utilisateurId(participation.getUtilisateur().getId())
                .utilisateurNom(participation.getUtilisateur().getNom())
                .utilisateurPrenom(participation.getUtilisateur().getPrenom())
                .exerciseProgrammerId(participation.getExerciseProgrammer().getId())
                .exerciseProgrammerNom(participation.getExerciseProgrammer().getExercise().getNom())
                .coursId(coursId(participation.getExerciseProgrammer()))
                .coursTitre(coursTitre(participation.getExerciseProgrammer()))
                .etatSoumission(participation.getEtatSoumission())
                .note(participation.getNote())
                .appreciation(participation.getAppreciation())
                .dateDebut(participation.getDateDebut())
                .dateFin(participation.getDateFin())
                .dateSoumission(participation.getDateSoumission())
                .exerciseSnapshotId(participation.getExerciseSnapshotId())
                .build();
    }
    public ExerciseProgrammerResponseDTO toResponseDTO(ExerciseProgrammerEntity entity) {
        ExerciseEntity source = entity.getExercise();

        ExerciseProgrammerResponseDTO responseDTO = ExerciseProgrammerResponseDTO.builder()
                .id(entity.getId())
                .exerciseId(source.getId())  // expose snapshot/source exercise ID for /questions/exercise/{id}
                .baseExerciseId(entity.getBaseExerciseId() != null ? entity.getBaseExerciseId()
                        : (source.getParentExerciseId() != null ? source.getParentExerciseId() : source.getId()))
                .pendingExerciseId(entity.getPendingExerciseId())
                .dateDerniereModification(entity.getDateDerniereModification())
                .nom(source.getNom())
                .description(source.getDescription())
                .dateCreation(source.getDateCreation())
                .etat(entity.getEtat())
                .restriction(source.getRestriction())
                .niveau(source.getNiveau())
                .redacteurId(source.getRedacteur().getId())
                .programmeParId(entity.getProgrammePar().getId())
                .programmeParNom(entity.getProgrammePar().getNom())
                .programmeParPrenom(entity.getProgrammePar().getPrenom())
                .typeAssignation(entity.getTypeAssignation())
                .dateExoPrevue(entity.getDateExoPrevue())
                .dateDebutExoEffectif(entity.getDateDebutExoEffectif())
                .dateFinExoEffectif(entity.getDateFinExoEffectif())
                .coursId(coursId(entity))
                .coursTitre(coursTitre(entity))
                .build();

        responseDTO.setClassesDiffusees(entity.getClassesDiffusees() != null ?
                entity.getClassesDiffusees().stream()
                        .map(classe -> ClasseSummaryDTO.builder()
                                .id(classe.getId())
                                .nom(classe.getNom())
                                .niveau(classe.getNiveau())
                                .codeActivation(classe.getCodeActivation())
                                .build())
                        .collect(Collectors.toList()) : new ArrayList<>());

        responseDTO.setMatieres(source.getMatieres() != null ?
                source.getMatieres().stream()
                        .map(matiere -> MatiereSummaryDTO.builder()
                                .id(matiere.getId())
                                .nom(matiere.getNom())
                                .description(matiere.getDescription())
                                .build())
                        .collect(Collectors.toList()) : new ArrayList<>());

        responseDTO.setQuestions(source.getQuestions() != null ?
                source.getQuestions().stream()
                        .map(question -> QuestionReponseSummaryDTO.builder()
                                .id(question.getId())
                                .intitule(question.getIntitule())
                                .typeQuestion(question.getTypeQuestion())
                                .build())
                        .collect(Collectors.toList()) : new ArrayList<>());

        responseDTO.setCoursLies(source.getCoursLies() != null ?
                source.getCoursLies().stream()
                        .map(cours -> CoursSummaryDTO.builder()
                                .id(cours.getId())
                                .titre(cours.getTitre())
                                .description(cours.getDescription())
                                .build())
                        .collect(Collectors.toList()) : new ArrayList<>());

        responseDTO.setParticipations(entity.getParticipants() != null ?
                entity.getParticipants().stream()
                        .map(this::mapParticipationToDTO)
                        .collect(Collectors.toList()) : new ArrayList<>());

        return responseDTO;
    }

    /** Cours de rattachement (obligatoire ; null seulement sur d'anciennes lignes, ignorées). */
    public static String coursId(ExerciseProgrammerEntity entity) {
        return entity != null && entity.getCours() != null ? entity.getCours().getId() : null;
    }

    public static String coursTitre(ExerciseProgrammerEntity entity) {
        return entity != null && entity.getCours() != null ? entity.getCours().getTitre() : null;
    }

    public ExerciseProgrammerEntity toEntity(ExerciseProgrammer exerciseProgrammer) {
        return dozerMapperBean.map(exerciseProgrammer, ExerciseProgrammerEntity.class);
    }

    public ExerciseProgrammer toModel(ExerciseProgrammerEntity entity) {
        return dozerMapperBean.map(entity, ExerciseProgrammer.class);
    }
}