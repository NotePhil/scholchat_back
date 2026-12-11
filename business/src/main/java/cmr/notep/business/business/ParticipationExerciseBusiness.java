package cmr.notep.business.business;

import cmr.notep.business.exceptions.SchoolException;
import cmr.notep.business.exceptions.enums.SchoolErrorCode;
import cmr.notep.business.services.NotificationService;
import cmr.notep.interfaces.dto.ParticipationExerciseRequestDTO;
import cmr.notep.interfaces.dto.ParticipationExerciseResponseDTO;
import cmr.notep.modele.EtatSoumission;
import cmr.notep.modele.TypeAssignation;
import cmr.notep.ressourcesjpa.commun.DaoAccessorService;
import cmr.notep.ressourcesjpa.dao.ExerciseProgrammerEntity;
import cmr.notep.ressourcesjpa.dao.ParticiperExoEntity;
import cmr.notep.ressourcesjpa.dao.UtilisateursEntity;
import cmr.notep.ressourcesjpa.dao.ParticiperExoId;
import cmr.notep.ressourcesjpa.repository.ExerciseProgrammerRepository;
import cmr.notep.ressourcesjpa.repository.RepondreRepository;
import cmr.notep.ressourcesjpa.dao.ChoixReponseEntity;
import cmr.notep.ressourcesjpa.dao.QuestionReponseEntity;
import cmr.notep.ressourcesjpa.dao.RepondreEntity;
import cmr.notep.modele.TypeQuestion;
import cmr.notep.ressourcesjpa.repository.ParticiperExoRepository;
import cmr.notep.ressourcesjpa.repository.UtilisateursRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Component
@Slf4j
@RequiredArgsConstructor
public class ParticipationExerciseBusiness {

    private final DaoAccessorService daoAccessorService;
    private final NotificationService notificationService;

    public ParticipationExerciseResponseDTO participerAExercise(ParticipationExerciseRequestDTO requestDTO) {
        log.info("Participation de l'utilisateur {} à l'exercice programmé {}",
                requestDTO.getUtilisateurId(), requestDTO.getExerciseProgrammerId());

        // Vérifier l'existence de l'utilisateur
        UtilisateursEntity utilisateur = daoAccessorService.getRepository(UtilisateursRepository.class)
                .findById(requestDTO.getUtilisateurId())
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Utilisateur introuvable"));

        // Vérifier l'existence de l'exercice programmé
        ExerciseProgrammerEntity exerciseProgrammer = daoAccessorService.getRepository(ExerciseProgrammerRepository.class)
                .findById(requestDTO.getExerciseProgrammerId())
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice programmé introuvable"));

        // Date limite dépassée : on ne commence ni ne rend plus l'exercice
        verifierDateLimite(exerciseProgrammer);

        // Vérifier si la participation existe déjà
        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        if (repository.existsByUtilisateurIdAndExerciseProgrammerId(
                requestDTO.getUtilisateurId(), requestDTO.getExerciseProgrammerId())) {
            throw new SchoolException(SchoolErrorCode.ALREADY_EXISTS,
                    "L'utilisateur participe déjà à cet exercice");
        }

        // Créer la participation
        ParticiperExoEntity participation = new ParticiperExoEntity();
        participation.setId(new ParticiperExoId(requestDTO.getUtilisateurId(), requestDTO.getExerciseProgrammerId()));
        participation.setUtilisateur(utilisateur);
        participation.setExerciseProgrammer(exerciseProgrammer);
        participation.setDateDebut(requestDTO.getDateDebut() != null ? requestDTO.getDateDebut() : new Date());
        participation.setDateFin(requestDTO.getDateFin());
        participation.setNote(requestDTO.getNote());
        participation.setAppreciation(requestDTO.getAppreciation());
        participation.setEtatSoumission(requestDTO.getEtatSoumission() != null 
            ? requestDTO.getEtatSoumission() 
            : cmr.notep.modele.EtatSoumission.EN_COURS);
        if (exerciseProgrammer.getExercise() != null) {
            participation.setExerciseSnapshotId(exerciseProgrammer.getExercise().getId());
        }
        if (estUneSoumission(participation.getEtatSoumission())) {
            autoCorrigerQuestionsObjectives(requestDTO.getUtilisateurId(), exerciseProgrammer, participation.getExerciseSnapshotId());
            participation.setEtatSoumission(EtatSoumission.EN_ATTENTE_CORRECTION);
        }
        participation.setDateSoumission(new Date());

        ParticiperExoEntity savedParticipation = repository.save(participation);

        log.info("Participation créée avec succès");
        return mapToResponseDTO(savedParticipation);
    }

    public ParticipationExerciseResponseDTO mettreAJourParticipation(ParticipationExerciseRequestDTO requestDTO) {
        log.info("Mise à jour de la participation de l'utilisateur {} à l'exercice programmé {}",
                requestDTO.getUtilisateurId(), requestDTO.getExerciseProgrammerId());

        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        ParticiperExoEntity participation = repository
                .findByUtilisateurIdAndExerciseProgrammerId(
                        requestDTO.getUtilisateurId(), requestDTO.getExerciseProgrammerId())
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Participation introuvable"));

        // Mettre à jour les champs
        if (requestDTO.getDateDebut() != null) {
            participation.setDateDebut(requestDTO.getDateDebut());
        }
        if (requestDTO.getDateFin() != null) {
            participation.setDateFin(requestDTO.getDateFin());
        }
        if (requestDTO.getNote() != null) {
            participation.setNote(requestDTO.getNote());
        }
        if (requestDTO.getAppreciation() != null) {
            participation.setAppreciation(requestDTO.getAppreciation());
        }
        boolean soumission = estUneSoumission(requestDTO.getEtatSoumission());
        // L'élève (re)commence ou rend sa copie après la date limite : refusé. La correction du professeur
        // (CORRIGE / VALIDE, note, appréciation) reste possible à tout moment.
        if (soumission || EtatSoumission.EN_COURS.equals(requestDTO.getEtatSoumission())) {
            verifierDateLimite(participation.getExerciseProgrammer());
        }
        if (participation.getExerciseSnapshotId() == null && participation.getExerciseProgrammer() != null
                && participation.getExerciseProgrammer().getExercise() != null) {
            participation.setExerciseSnapshotId(participation.getExerciseProgrammer().getExercise().getId());
        }
        if (soumission) {
            // L'élève rend sa copie (le web/mobile envoient SOUMIS) : les QCM / Vrai-Faux sont corrigés
            // automatiquement et la copie part dans la liste « à corriger » du professeur.
            autoCorrigerQuestionsObjectives(requestDTO.getUtilisateurId(), participation.getExerciseProgrammer(),
                    participation.getExerciseSnapshotId());
            participation.setEtatSoumission(EtatSoumission.EN_ATTENTE_CORRECTION);
        } else if (requestDTO.getEtatSoumission() != null) {
            participation.setEtatSoumission(requestDTO.getEtatSoumission());
        }

        ParticiperExoEntity updatedParticipation = repository.save(participation);

        // Notify professor when student submits a DEVOIR
        if (soumission) {
            try {
                ExerciseProgrammerEntity prog = updatedParticipation.getExerciseProgrammer();
                if (TypeAssignation.DEVOIR.equals(prog.getTypeAssignation())) {
                    String studentName = updatedParticipation.getUtilisateur().getPrenom()
                            + " " + updatedParticipation.getUtilisateur().getNom();
                    notificationService.createDevoirSoumisNotification(
                            prog.getId(),
                            prog.getExercise().getNom(),
                            updatedParticipation.getUtilisateur().getId(),
                            studentName,
                            prog.getProgrammePar().getId());
                }
            } catch (Exception e) {
                log.error("Failed to send devoir soumis notification: {}", e.getMessage());
            }
        }

        log.info("Participation mise à jour avec succès");
        return mapToResponseDTO(updatedParticipation);
    }

    public List<ParticipationExerciseResponseDTO> obtenirParticipationsParUtilisateur(String utilisateurId) {
        log.info("Récupération des participations de l'utilisateur: {}", utilisateurId);

        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        return repository.findByUtilisateurId(utilisateurId)
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    public List<ParticipationExerciseResponseDTO> obtenirParticipationsParExercise(String exerciseProgrammerId) {
        log.info("Récupération des participations à l'exercice programmé: {}", exerciseProgrammerId);
        return daoAccessorService.getRepository(ParticiperExoRepository.class)
                .findByExerciseProgrammerId(exerciseProgrammerId)
                .stream().map(this::mapToResponseDTO).collect(Collectors.toList());
    }

    public List<ParticipationExerciseResponseDTO> obtenirParticipationsEnAttenteCorrection(String exerciseProgrammerId) {
        log.info("Récupération des participations EN_ATTENTE_CORRECTION pour l'exercice: {}", exerciseProgrammerId);
        return daoAccessorService.getRepository(ParticiperExoRepository.class)
                .findByExerciseProgrammerId(exerciseProgrammerId)
                .stream()
                .filter(p -> aCorriger(p.getEtatSoumission()))
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    public List<ParticipationExerciseResponseDTO> obtenirToutesParticipationsACorriger(String professeurId) {
        log.info("Récupération de toutes les participations à corriger pour le professeur: {}", professeurId);
        return daoAccessorService.getRepository(ParticiperExoRepository.class)
                .findAll()
                .stream()
                .filter(p -> aCorriger(p.getEtatSoumission())
                    && p.getExerciseProgrammer().getProgrammePar().getId().equals(professeurId))
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    /**
     * Élèves des classes de l'exercice programmé (rôle élève DANS la classe : un professeur ou un parent membre
     * n'est pas noté), triés par nom.
     */
    private java.util.Map<String, UtilisateursEntity> elevesDeLExercice(ExerciseProgrammerEntity ep) {
        java.util.Map<String, UtilisateursEntity> eleves = new java.util.LinkedHashMap<>();
        if (ep.getClassesDiffusees() == null) return eleves;
        cmr.notep.ressourcesjpa.repository.AccederRepository accederRepo =
                daoAccessorService.getRepository(cmr.notep.ressourcesjpa.repository.AccederRepository.class);
        UtilisateursRepository userRepo = daoAccessorService.getRepository(UtilisateursRepository.class);
        ep.getClassesDiffusees().forEach(classe -> accederRepo.findByClasseId(classe.getId()).forEach(acces -> {
            String profil = AccederBusiness.normaliserProfil(acces.getProfil());
            boolean eleve = profil != null ? AccederBusiness.PROFIL_ELEVE.equals(profil)
                    : userRepo.hasEleveRow(acces.getUtilisateurId());
            if (eleve && acces.getUtilisateur() != null) {
                eleves.putIfAbsent(acces.getUtilisateurId(), acces.getUtilisateur());
            }
        }));
        return eleves;
    }

    public List<ParticipationExerciseResponseDTO> obtenirGrilleNotationDirecte(String exerciseProgrammerId) {
        ExerciseProgrammerEntity ep = daoAccessorService.getRepository(ExerciseProgrammerRepository.class)
                .findById(exerciseProgrammerId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice programmé introuvable"));
        java.util.Map<String, ParticiperExoEntity> participations = daoAccessorService
                .getRepository(ParticiperExoRepository.class).findByExerciseProgrammerId(exerciseProgrammerId).stream()
                .collect(Collectors.toMap(p -> p.getUtilisateur().getId(), p -> p, (a, b) -> a));
        java.util.Map<String, UtilisateursEntity> eleves = elevesDeLExercice(ep);
        // Un élève qui a une copie mais a quitté la classe reste visible
        participations.values().forEach(p -> eleves.putIfAbsent(p.getUtilisateur().getId(), p.getUtilisateur()));
        return eleves.values().stream()
                .map(eleve -> {
                    ParticiperExoEntity p = participations.get(eleve.getId());
                    if (p != null) return mapToResponseDTO(p);
                    return ParticipationExerciseResponseDTO.builder()
                            .utilisateurId(eleve.getId())
                            .utilisateurNom(eleve.getNom())
                            .utilisateurPrenom(eleve.getPrenom())
                            .exerciseProgrammerId(ep.getId())
                            .exerciseProgrammerNom(ep.getExercise() != null ? ep.getExercise().getNom() : null)
                            .build();
                })
                .sorted(java.util.Comparator.comparing(
                        d -> ((d.getUtilisateurNom() == null ? "" : d.getUtilisateurNom()) + " "
                                + (d.getUtilisateurPrenom() == null ? "" : d.getUtilisateurPrenom())).toLowerCase()))
                .collect(Collectors.toList());
    }

    /**
     * Note + appréciation saisies directement par le professeur (évaluation sur papier) : la participation est
     * créée si l'élève n'a rien rendu en ligne, et passe à CORRIGE.
     */
    public ParticipationExerciseResponseDTO noterDirectement(ParticipationExerciseRequestDTO requestDTO,
                                                            UtilisateursEntity professeur) {
        if (requestDTO.getUtilisateurId() == null || requestDTO.getExerciseProgrammerId() == null) {
            throw new SchoolException(SchoolErrorCode.INVALID_INPUT, "Élève et exercice requis");
        }
        String note = requestDTO.getNote() == null ? "" : requestDTO.getNote().trim();
        if (note.isEmpty()) {
            throw new SchoolException(SchoolErrorCode.INVALID_INPUT, "La note est obligatoire");
        }
        ExerciseProgrammerEntity ep = daoAccessorService.getRepository(ExerciseProgrammerRepository.class)
                .findById(requestDTO.getExerciseProgrammerId())
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice programmé introuvable"));
        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        ParticiperExoEntity participation = repository
                .findByUtilisateurIdAndExerciseProgrammerId(requestDTO.getUtilisateurId(), ep.getId())
                .orElse(null);
        if (participation == null) {
            UtilisateursEntity eleve = elevesDeLExercice(ep).get(requestDTO.getUtilisateurId());
            if (eleve == null) {
                throw new SchoolException(SchoolErrorCode.INVALID_OPERATION,
                        "Cet utilisateur n'est pas un élève des classes de cet exercice");
            }
            participation = new ParticiperExoEntity();
            participation.setId(new ParticiperExoId(eleve.getId(), ep.getId()));
            participation.setUtilisateur(eleve);
            participation.setExerciseProgrammer(ep);
            participation.setDateDebut(new Date());
        }
        participation.setNote(note);
        participation.setAppreciation(requestDTO.getAppreciation() == null || requestDTO.getAppreciation().isBlank()
                ? null : requestDTO.getAppreciation().trim());
        participation.setEtatSoumission(EtatSoumission.CORRIGE);
        if (participation.getDateSoumission() == null) {
            participation.setDateSoumission(new Date());
        }
        ParticiperExoEntity saved = repository.save(participation);

        try {
            String nomProf = professeur == null ? "Votre professeur"
                    : ((professeur.getPrenom() == null ? "" : professeur.getPrenom()) + " "
                            + (professeur.getNom() == null ? "" : professeur.getNom())).trim();
            notificationService.createCorrectionDisponibleNotification(ep.getId(),
                    ep.getExercise() != null ? ep.getExercise().getNom() : "", saved.getUtilisateur().getId(),
                    professeur != null ? professeur.getId() : null, nomProf, note);
        } catch (Exception e) {
            log.error("Notification de note non envoyée : {}", e.getMessage());
        }
        return mapToResponseDTO(saved);
    }

    /**
     * L'élève n'ayant pas encore soumis accepte la mise à jour d'un exercice programmé modifié par le professeur :
     * sa participation est rattachée au nouvel instantané ({@code pendingExerciseId}) pour que son interface
     * affiche les questions mises à jour.
     */
    public ParticipationExerciseResponseDTO accepterMiseAJourExercise(String exerciseProgrammerId, String utilisateurId) {
        UtilisateursEntity utilisateur = daoAccessorService.getRepository(UtilisateursRepository.class)
                .findById(utilisateurId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Utilisateur introuvable"));
        ExerciseProgrammerEntity ep = daoAccessorService.getRepository(ExerciseProgrammerRepository.class)
                .findById(exerciseProgrammerId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice programmé introuvable"));

        verifierDateLimite(ep);

        if (ep.getPendingExerciseId() == null || ep.getPendingExerciseId().isBlank()) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "Aucune mise à jour n'est disponible pour cet exercice.");
        }

        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        ParticiperExoEntity participation = repository
                .findByUtilisateurIdAndExerciseProgrammerId(utilisateurId, exerciseProgrammerId)
                .orElse(null);

        if (participation != null && participation.getEtatSoumission() != null
                && participation.getEtatSoumission() != EtatSoumission.EN_COURS) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "Vous avez déjà soumis cet exercice : votre copie reste inchangée.");
        }

        if (participation == null) {
            participation = new ParticiperExoEntity();
            participation.setId(new ParticiperExoId(utilisateurId, exerciseProgrammerId));
            participation.setUtilisateur(utilisateur);
            participation.setExerciseProgrammer(ep);
            participation.setEtatSoumission(EtatSoumission.EN_COURS);
            participation.setDateDebut(new Date());
            participation.setDateSoumission(new Date());
        }
        participation.setExerciseSnapshotId(ep.getPendingExerciseId());
        ParticiperExoEntity saved = repository.save(participation);
        log.info("Utilisateur {} a accepté la mise à jour ({}) de l'exercice programmé {}",
                utilisateurId, ep.getPendingExerciseId(), exerciseProgrammerId);
        return mapToResponseDTO(saved);
    }

    public void supprimerParticipation(String utilisateurId, String exerciseProgrammerId) {
        log.info("Suppression de la participation de l'utilisateur {} à l'exercice {}",
                utilisateurId, exerciseProgrammerId);

        ParticiperExoRepository repository = daoAccessorService.getRepository(ParticiperExoRepository.class);
        ParticiperExoEntity participation = repository
                .findByUtilisateurIdAndExerciseProgrammerId(utilisateurId, exerciseProgrammerId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Participation introuvable"));

        repository.delete(participation);
        log.info("Participation supprimée avec succès");
    }

    /** Refuse de commencer ou de rendre un exercice dont la date de fin est dépassée. */
    private static void verifierDateLimite(ExerciseProgrammerEntity prog) {
        if (prog != null && prog.getDateFinExoEffectif() != null
                && prog.getDateFinExoEffectif().before(new Date())) {
            throw new SchoolException(SchoolErrorCode.DATE_LIMITE_DEPASSEE,
                    "La date limite de cet exercice est dépassée : il ne peut plus être rendu.");
        }
    }

    private static boolean estUneSoumission(EtatSoumission etat) {
        return EtatSoumission.SOUMIS.equals(etat) || EtatSoumission.EN_ATTENTE_CORRECTION.equals(etat);
    }

    /** Copies rendues et pas encore corrigées (les anciennes copies SOUMIS comprises). */
    private static boolean aCorriger(EtatSoumission etat) {
        return estUneSoumission(etat);
    }

    private static String normaliser(String v) {
        if (v == null) return "";
        String n = java.text.Normalizer.normalize(v.trim().toLowerCase(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        if (n.equals("true") || n.equals("vrai")) return "vrai";
        if (n.equals("false") || n.equals("faux")) return "faux";
        return n;
    }

    /**
     * Corrige les questions à réponse fermée (QCM, Vrai/Faux) encore non corrigées : la réponse
     * (texte du choix, ou son id) est comparée au(x) choix correct(s), à défaut à la réponse attendue
     * de la question. Pose estCorrecte et la note « obtenus/max » ; le professeur peut ensuite corriger.
     */
    private void autoCorrigerQuestionsObjectives(String utilisateurId, ExerciseProgrammerEntity prog,
                                                 String exerciseSnapshotId) {
        try {
            String targetExerciseId = (exerciseSnapshotId != null && !exerciseSnapshotId.isBlank())
                    ? exerciseSnapshotId
                    : (prog != null && prog.getExercise() != null ? prog.getExercise().getId() : null);
            if (targetExerciseId == null) return;
            RepondreRepository repondreRepository = daoAccessorService.getRepository(RepondreRepository.class);
            for (RepondreEntity r : repondreRepository.findByUtilisateurIdAndExerciseId(utilisateurId, targetExerciseId)) {
                QuestionReponseEntity q = r.getQuestion();
                if (q == null || r.getEstCorrecte() != null) continue;
                if (q.getTypeQuestion() != TypeQuestion.QCM && q.getTypeQuestion() != TypeQuestion.VRAI_FAUX) continue;
                java.util.Set<String> attendues = new java.util.HashSet<>();
                if (q.getChoixReponses() != null) {
                    // Un client peut avoir envoyé l'id du choix : on conserve son libellé (lisible par le professeur).
                    for (ChoixReponseEntity c : q.getChoixReponses()) {
                        if (c.getId() != null && c.getId().equals(r.getReponseUtilisateur()) && c.getTexte() != null) {
                            r.setReponseUtilisateur(c.getTexte());
                            break;
                        }
                    }
                    for (ChoixReponseEntity c : q.getChoixReponses()) {
                        if (Boolean.TRUE.equals(c.getEstCorrect())) {
                            attendues.add(normaliser(c.getTexte()));
                            if (c.getId() != null) attendues.add(normaliser(c.getId()));
                        }
                    }
                }
                if (attendues.isEmpty() && q.getReponse() != null && !q.getReponse().isBlank()) {
                    attendues.add(normaliser(q.getReponse()));
                }
                if (attendues.isEmpty()) continue; // pas de corrigé : correction manuelle
                boolean correcte = attendues.contains(normaliser(r.getReponseUtilisateur()));
                int max = q.getPoints() != null && q.getPoints() > 0 ? q.getPoints() : 1;
                r.setEstCorrecte(correcte);
                if (r.getNote() == null || r.getNote().isBlank()) r.setNote((correcte ? max : 0) + "/" + max);
                repondreRepository.save(r);
            }
        } catch (Exception e) {
            log.warn("Correction automatique impossible pour {} : {}", utilisateurId, e.getMessage());
        }
    }

    private ParticipationExerciseResponseDTO mapToResponseDTO(ParticiperExoEntity participation) {
        return ParticipationExerciseResponseDTO.builder()
                .utilisateurId(participation.getUtilisateur().getId())
                .utilisateurNom(participation.getUtilisateur().getNom())
                .utilisateurPrenom(participation.getUtilisateur().getPrenom())
                .exerciseProgrammerId(participation.getExerciseProgrammer().getId())
                .exerciseProgrammerNom(participation.getExerciseProgrammer().getExercise().getNom())
                .coursId(cmr.notep.business.business.mappers.ExerciseProgrammerMapper.coursId(participation.getExerciseProgrammer()))
                .coursTitre(cmr.notep.business.business.mappers.ExerciseProgrammerMapper.coursTitre(participation.getExerciseProgrammer()))
                .etatSoumission(participation.getEtatSoumission())
                .note(participation.getNote())
                .appreciation(participation.getAppreciation())
                .dateDebut(participation.getDateDebut())
                .dateFin(participation.getDateFin())
                .dateSoumission(participation.getDateSoumission())
                .exerciseSnapshotId(participation.getExerciseSnapshotId())
                .build();
    }
}