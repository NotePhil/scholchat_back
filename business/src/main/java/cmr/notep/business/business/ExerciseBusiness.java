package cmr.notep.business.business;

import cmr.notep.business.security.UserSubtypeService;

import cmr.notep.business.exceptions.SchoolException;
import cmr.notep.business.exceptions.enums.SchoolErrorCode;
import cmr.notep.business.services.MediaService;
import cmr.notep.business.services.NotificationService;
import cmr.notep.interfaces.dto.ChoixReponseDTO;
import cmr.notep.interfaces.dto.ExerciseCompleteUpdateDTO;
import cmr.notep.interfaces.dto.QuestionReponseRequestDTO;
import cmr.notep.interfaces.modeles.Exercise;
import cmr.notep.interfaces.modeles.Media;
import cmr.notep.modele.EtatCours;
import cmr.notep.modele.EtatExercise;
import cmr.notep.modele.EtatSoumission;
import cmr.notep.modele.EtatX;
import cmr.notep.modele.ListeNiveau;
import cmr.notep.ressourcesjpa.commun.DaoAccessorService;
import cmr.notep.ressourcesjpa.dao.*;
import cmr.notep.ressourcesjpa.repository.*;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static cmr.notep.business.config.BusinessConfig.dozerMapperBean;

@Component
@Slf4j
@RequiredArgsConstructor
@Transactional
public class ExerciseBusiness {

    private final UserSubtypeService userSubtypeService;
    private final DaoAccessorService daoAccessorService;
    private final NotificationService notificationService;
    private final MediaService mediaService;

    public Exercise creerExercise(Exercise exercise) {
        log.info("Création d'un nouvel exercice: {}", exercise.getNom());
        UtilisateursEntity professeur = userSubtypeService.findProfesseur(exercise.getRedacteurId())
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Professeur introuvable"));
        ExerciseEntity entity = dozerMapperBean.map(exercise, ExerciseEntity.class);
        entity.setId(UUID.randomUUID().toString());
        entity.setRedacteur(professeur);
        entity.setDateCreation(new Date());
        if (entity.getCoursLies() == null) {
            entity.setCoursLies(new ArrayList<>());
        }
        if (entity.getEtat() == null) {
            entity.setEtat(EtatExercise.ACTIF);  // Par défaut, ACTIF
        }
        if (entity.getRestriction() == null) {
            entity.setRestriction("PRIVE");
        }
        entity.setEstSnapshot(false);
        entity.setVersion(1);
        ExerciseEntity savedEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(entity);
        log.info("Exercise créé avec ID: {}", savedEntity.getId());

        // Send notification for exercise creation
        try {
            String profName = professeur.getPrenom() + " " + professeur.getNom();
            notificationService.createExerciseCreatedNotification(
                savedEntity.getId(), savedEntity.getNom(),
                professeur.getId(), profName);
        } catch (Exception e) {
            log.error("Failed to send exercise creation notification: {}", e.getMessage());
        }

        return dozerMapperBean.map(savedEntity, Exercise.class);
    }



    public ExerciseEntity obtenirExerciseEntityParId(String exerciseId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
    }

    public List<ExerciseEntity> obtenirExercisesEntityParProfesseur(String professeurId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByRedacteurId(professeurId);
    }

    public List<ExerciseEntity> obtenirExercisesEntityParNiveau(ListeNiveau niveau) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByNiveau(niveau);
    }

    public List<ExerciseEntity> obtenirExercisesEntityAccessibles(String userId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findAccessibleExercises(userId);
    }

    public List<ExerciseEntity> obtenirExercisesEntityParCours(String coursId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByCoursId(coursId);
    }
    public ExerciseEntity lierExerciseAMatiere(String exerciseId, String matiereId) {
        ExerciseEntity exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
        MatiereEntity matiereEntity = daoAccessorService.getRepository(MatiereRepository.class)
                .findById(matiereId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Matière introuvable"));
        if (!exerciseEntity.getMatieres().contains(matiereEntity)) {
            exerciseEntity.getMatieres().add(matiereEntity);
            exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(exerciseEntity);
        }
        return exerciseEntity;
    }
    public ExerciseEntity delierExerciseDeMatiere(String exerciseId, String matiereId) {
        ExerciseEntity exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));

        MatiereEntity matiereEntity = daoAccessorService.getRepository(MatiereRepository.class)
                .findById(matiereId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Matière introuvable"));

        if (exerciseEntity.getMatieres().contains(matiereEntity)) {
            exerciseEntity.getMatieres().remove(matiereEntity);
            exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(exerciseEntity);
        }

        return exerciseEntity;
    }

    public Exercise mettreAJourExercise(String exerciseId, Exercise exercise) {
        log.info("Mise à jour de l'exercice: {}", exerciseId);
        ExerciseEntity existingEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));

        if (exercise.getNom() != null) {
            existingEntity.setNom(exercise.getNom());
        }
        if (exercise.getDescription() != null) {
            existingEntity.setDescription(exercise.getDescription());
        }
        if (exercise.getEtat() != null) {
            existingEntity.setEtat(exercise.getEtat());
        }
        if (exercise.getRestriction() != null) {
            existingEntity.setRestriction(exercise.getRestriction());
        }
        if (exercise.getNiveau() != null) {
            existingEntity.setNiveau(exercise.getNiveau());
        }

        ExerciseEntity updatedEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(existingEntity);
        return dozerMapperBean.map(updatedEntity, Exercise.class);
    }

    public void supprimerExercise(String exerciseId) {
        log.info("Suppression de l'exercice: {}", exerciseId);
        ExerciseEntity exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
        daoAccessorService.getRepository(ExerciseRepository.class).delete(exerciseEntity);
    }

    public Exercise obtenirExerciseParId(String exerciseId) {
        return dozerMapperBean.map(
                daoAccessorService.getRepository(ExerciseRepository.class)
                        .findById(exerciseId)
                        .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable")),
                Exercise.class
        );
    }

    public List<Exercise> obtenirExercisesParProfesseur(String professeurId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByRedacteurId(professeurId)
                .stream()
                .map(e -> dozerMapperBean.map(e, Exercise.class))
                .collect(Collectors.toList());
    }

    public List<Exercise> obtenirExercisesParNiveau(ListeNiveau niveau) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByNiveau(niveau)
                .stream()
                .map(e -> dozerMapperBean.map(e, Exercise.class))
                .collect(Collectors.toList());
    }

    public List<Exercise> obtenirExercisesAccessibles(String userId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findAccessibleExercises(userId)
                .stream()
                .map(e -> dozerMapperBean.map(e, Exercise.class))
                .collect(Collectors.toList());
    }

    public List<Exercise> obtenirExercisesParCours(String coursId) {
        return daoAccessorService.getRepository(ExerciseRepository.class)
                .findByCoursId(coursId)
                .stream()
                .map(e -> dozerMapperBean.map(e, Exercise.class))
                .collect(Collectors.toList());
    }

    public ExerciseEntity lierExerciseACours(String exerciseId, String coursId) {
        ExerciseEntity exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
        CoursEntity coursEntity = daoAccessorService.getRepository(CoursRepository.class)
                .findById(coursId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Cours introuvable"));

        if (!exerciseEntity.getCoursLies().contains(coursEntity)) {
            exerciseEntity.getCoursLies().add(coursEntity);
            exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(exerciseEntity);
        }

        return exerciseEntity;
    }

    public ExerciseEntity delierExerciseDeCours(String exerciseId, String coursId) {
        ExerciseEntity exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class)
                .findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
        CoursEntity coursEntity = daoAccessorService.getRepository(CoursRepository.class)
                .findById(coursId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Cours introuvable"));

        exerciseEntity.getCoursLies().remove(coursEntity);
        exerciseEntity = daoAccessorService.getRepository(ExerciseRepository.class).save(exerciseEntity);

        return exerciseEntity;
    }

    /**
     * Crée un instantané (snapshot) autonome et figé d'un exercice de base (métadonnées, matières, cours liés,
     * questions, choix et références médias). Les instantanés ont {@code estSnapshot = true} afin de ne pas
     * apparaître dans la bibliothèque d'exercices du professeur.
     */
    public ExerciseEntity creerSnapshot(ExerciseEntity source) {
        ExerciseRepository exerciseRepo = daoAccessorService.getRepository(ExerciseRepository.class);
        QuestionReponseRepository questionRepo = daoAccessorService.getRepository(QuestionReponseRepository.class);

        ExerciseEntity snapshot = new ExerciseEntity();
        snapshot.setId(UUID.randomUUID().toString());
        snapshot.setNom(source.getNom());
        snapshot.setDescription(source.getDescription());
        snapshot.setDateCreation(source.getDateCreation() != null ? source.getDateCreation() : new Date());
        snapshot.setEtat(source.getEtat() != null ? source.getEtat() : EtatExercise.ACTIF);
        snapshot.setRestriction(source.getRestriction() != null ? source.getRestriction() : "PRIVE");
        snapshot.setNiveau(source.getNiveau());
        snapshot.setRedacteur(source.getRedacteur());
        snapshot.setEstSnapshot(true);
        snapshot.setParentExerciseId(source.getParentExerciseId() != null ? source.getParentExerciseId() : source.getId());
        snapshot.setVersion(source.getVersion() != null ? source.getVersion() : 1);
        if (source.getMatieres() != null) {
            snapshot.setMatieres(new ArrayList<>(source.getMatieres()));
        }
        if (source.getCoursLies() != null) {
            snapshot.setCoursLies(new ArrayList<>(source.getCoursLies()));
        }
        snapshot = exerciseRepo.save(snapshot);

        List<QuestionReponseEntity> sourceQuestions = questionRepo.findByExerciseId(source.getId());
        List<QuestionReponseEntity> clonedQuestions = new ArrayList<>();
        for (QuestionReponseEntity sq : sourceQuestions) {
            QuestionReponseEntity qCopy = new QuestionReponseEntity();
            qCopy.setId(UUID.randomUUID().toString());
            qCopy.setIntitule(sq.getIntitule());
            qCopy.setReponse(sq.getReponse());
            qCopy.setTypeQuestion(sq.getTypeQuestion());
            qCopy.setPoints(sq.getPoints());
            qCopy.setExercise(snapshot);

            if (sq.getChoixReponses() != null) {
                for (ChoixReponseEntity sc : sq.getChoixReponses()) {
                    ChoixReponseEntity cCopy = new ChoixReponseEntity();
                    cCopy.setId(UUID.randomUUID().toString());
                    cCopy.setTexte(sc.getTexte());
                    cCopy.setEstCorrect(sc.getEstCorrect());
                    cCopy.setOrdreAffichage(sc.getOrdreAffichage());
                    cCopy.setQuestion(qCopy);
                    qCopy.getChoixReponses().add(cCopy);
                }
            }
            if (sq.getMedias() != null) {
                for (MediaEntity sm : sq.getMedias()) {
                    MediaEntity mCopy = new MediaEntity();
                    mCopy.setId(UUID.randomUUID().toString());
                    mCopy.setQuestion(qCopy);
                    mCopy.setBucketName(sm.getBucketName());
                    mCopy.setContentType(sm.getContentType());
                    mCopy.setMediaType(sm.getMediaType());
                    mCopy.setFileName(sm.getFileName());
                    mCopy.setFilePath(sm.getFilePath());
                    mCopy.setFileType(sm.getFileType());
                    mCopy.setFileSize(sm.getFileSize());
                    mCopy.setOwnerId(sm.getOwnerId());
                    mCopy.setUploadedDate(sm.getUploadedDate() != null ? sm.getUploadedDate() : LocalDateTime.now());
                    qCopy.getMedias().add(mCopy);
                }
            }
            clonedQuestions.add(questionRepo.save(qCopy));
        }
        snapshot.setQuestions(clonedQuestions);
        return snapshot;
    }

    /**
     * Si l'exercice de base possède encore des programmations legacy pointant directement vers lui ou des réponses
     * d'élèves attachées à ses questions, déplace ses questions existantes (en conservant leurs identifiants afin
     * de ne casser aucune réponse existante) vers un instantané figé et y rattache ces programmations.
     *
     * @param clonerSurBase si vrai, recopie aussi les questions existantes (avec de nouveaux IDs) sur l'exercice de base.
     * @return vrai si un détachement a été effectué.
     */
    public boolean detacherProgrammationsExistantes(ExerciseEntity base, boolean clonerSurBase) {
        if (Boolean.TRUE.equals(base.getEstSnapshot())) {
            return false;
        }
        ExerciseProgrammerRepository epRepo = daoAccessorService.getRepository(ExerciseProgrammerRepository.class);
        RepondreRepository repondreRepo = daoAccessorService.getRepository(RepondreRepository.class);
        ExerciseRepository exerciseRepo = daoAccessorService.getRepository(ExerciseRepository.class);
        QuestionReponseRepository questionRepo = daoAccessorService.getRepository(QuestionReponseRepository.class);

        List<ExerciseProgrammerEntity> directProgs = epRepo.findByExerciseId(base.getId());
        boolean hasAnswers = !repondreRepo.findByExerciseId(base.getId()).isEmpty();
        if (directProgs.isEmpty() && !hasAnswers) {
            return false;
        }

        // 1. Créer un instantané figé qui hérite des questions originales (IDs préservés -> RepondreEntity intacts)
        ExerciseEntity frozen = new ExerciseEntity();
        frozen.setId(UUID.randomUUID().toString());
        frozen.setNom(base.getNom());
        frozen.setDescription(base.getDescription());
        frozen.setDateCreation(base.getDateCreation() != null ? base.getDateCreation() : new Date());
        frozen.setEtat(base.getEtat() != null ? base.getEtat() : EtatExercise.ACTIF);
        frozen.setRestriction(base.getRestriction() != null ? base.getRestriction() : "PRIVE");
        frozen.setNiveau(base.getNiveau());
        frozen.setRedacteur(base.getRedacteur());
        frozen.setEstSnapshot(true);
        frozen.setParentExerciseId(base.getId());
        frozen.setVersion(base.getVersion() != null ? base.getVersion() : 1);
        if (base.getMatieres() != null) {
            frozen.setMatieres(new ArrayList<>(base.getMatieres()));
        }
        if (base.getCoursLies() != null) {
            frozen.setCoursLies(new ArrayList<>(base.getCoursLies()));
        }
        frozen = exerciseRepo.save(frozen);

        // 2. Déplacer les questions originales vers l'instantané figé (leurs IDs ne changent pas)
        List<QuestionReponseEntity> existingQuestions = new ArrayList<>(questionRepo.findByExerciseId(base.getId()));
        if (base.getQuestions() != null) {
            base.getQuestions().clear();
        }
        for (QuestionReponseEntity q : existingQuestions) {
            q.setExercise(frozen);
            questionRepo.save(q);
        }
        frozen.setQuestions(existingQuestions);

        // 3. Re-pointer les programmations legacy vers l'instantané figé tout en gardant baseExerciseId
        for (ExerciseProgrammerEntity ep : directProgs) {
            ep.setExercise(frozen);
            if (ep.getBaseExerciseId() == null) {
                ep.setBaseExerciseId(base.getId());
            }
            epRepo.save(ep);
        }

        // 4. Si demandé (ex: appel unitaire POST /questions), cloner les questions existantes sur la base
        if (clonerSurBase) {
            for (QuestionReponseEntity sq : existingQuestions) {
                QuestionReponseEntity qCopy = new QuestionReponseEntity();
                qCopy.setId(UUID.randomUUID().toString());
                qCopy.setIntitule(sq.getIntitule());
                qCopy.setReponse(sq.getReponse());
                qCopy.setTypeQuestion(sq.getTypeQuestion());
                qCopy.setPoints(sq.getPoints());
                qCopy.setExercise(base);
                if (sq.getChoixReponses() != null) {
                    for (ChoixReponseEntity sc : sq.getChoixReponses()) {
                        ChoixReponseEntity cCopy = new ChoixReponseEntity();
                        cCopy.setId(UUID.randomUUID().toString());
                        cCopy.setTexte(sc.getTexte());
                        cCopy.setEstCorrect(sc.getEstCorrect());
                        cCopy.setOrdreAffichage(sc.getOrdreAffichage());
                        cCopy.setQuestion(qCopy);
                        qCopy.getChoixReponses().add(cCopy);
                    }
                }
                if (sq.getMedias() != null) {
                    for (MediaEntity sm : sq.getMedias()) {
                        MediaEntity mCopy = new MediaEntity();
                        mCopy.setId(UUID.randomUUID().toString());
                        mCopy.setQuestion(qCopy);
                        mCopy.setBucketName(sm.getBucketName());
                        mCopy.setContentType(sm.getContentType());
                        mCopy.setMediaType(sm.getMediaType());
                        mCopy.setFileName(sm.getFileName());
                        mCopy.setFilePath(sm.getFilePath());
                        mCopy.setFileType(sm.getFileType());
                        mCopy.setFileSize(sm.getFileSize());
                        mCopy.setOwnerId(sm.getOwnerId());
                        mCopy.setUploadedDate(sm.getUploadedDate() != null ? sm.getUploadedDate() : LocalDateTime.now());
                        qCopy.getMedias().add(mCopy);
                    }
                }
                questionRepo.save(qCopy);
            }
        }

        log.info("Exercice {} détaché : {} programmation(s) et {} question(s) figées dans l'instantané {}",
                base.getId(), directProgs.size(), existingQuestions.size(), frozen.getId());
        return true;
    }

    /**
     * Met à jour l'exercice de base (métadonnées, matières et questions) en une transaction sans jamais
     * altérer les programmations existantes ni les copies déjà soumises. Si {@code notifierEleves} est vrai,
     * crée un nouvel instantané et notifie les élèves n'ayant pas encore soumis une programmation active afin
     * qu'ils puissent accepter et actualiser l'exercice sur leur interface.
     */
    public ExerciseEntity mettreAJourExerciseComplet(String exerciseId, ExerciseCompleteUpdateDTO request) {
        ExerciseRepository exerciseRepo = daoAccessorService.getRepository(ExerciseRepository.class);
        MatiereRepository matiereRepo = daoAccessorService.getRepository(MatiereRepository.class);
        QuestionReponseRepository questionRepo = daoAccessorService.getRepository(QuestionReponseRepository.class);
        MediaRepository mediaRepo = daoAccessorService.getRepository(MediaRepository.class);

        ExerciseEntity base = exerciseRepo.findById(exerciseId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Exercice introuvable"));
        if (Boolean.TRUE.equals(base.getEstSnapshot())) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "Impossible de modifier directement un instantané d'exercice programmé ; modifiez l'exercice de base.");
        }

        // 1. Isoler d'éventuelles programmations legacy / réponses encore liées directement à l'exercice de base
        boolean detached = detacherProgrammationsExistantes(base, false);

        // 2. Mettre à jour les métadonnées
        if (request.getNom() != null && !request.getNom().isBlank()) {
            base.setNom(request.getNom().trim());
        }
        if (request.getDescription() != null) {
            base.setDescription(request.getDescription());
        }
        if (request.getNiveau() != null) {
            base.setNiveau(request.getNiveau());
        }
        if (request.getRestriction() != null) {
            base.setRestriction(request.getRestriction());
        }
        if (request.getEtat() != null) {
            base.setEtat(request.getEtat());
        }
        base.setVersion((base.getVersion() != null ? base.getVersion() : 1) + 1);

        // 3. Synchroniser les matières si fournies
        if (request.getMatiereIds() != null) {
            List<MatiereEntity> newMatieres = new ArrayList<>();
            for (String matiereId : request.getMatiereIds()) {
                if (matiereId != null && !matiereId.isBlank()) {
                    matiereRepo.findById(matiereId).ifPresent(m -> {
                        if (!newMatieres.contains(m)) newMatieres.add(m);
                    });
                }
            }
            base.setMatieres(newMatieres);
        }
        base = exerciseRepo.save(base);

        // 4. Synchroniser les questions si fournies
        if (request.getQuestions() != null) {
            String ownerId = base.getRedacteur() != null ? base.getRedacteur().getId() : null;
            List<QuestionReponseEntity> currentQuestions = detached
                    ? new ArrayList<>()
                    : new ArrayList<>(questionRepo.findByExerciseId(base.getId()));
            Map<String, QuestionReponseEntity> byId = new HashMap<>();
            for (QuestionReponseEntity q : currentQuestions) {
                byId.put(q.getId(), q);
            }

            Set<String> keptIds = new HashSet<>();
            List<QuestionReponseEntity> finalQuestions = new ArrayList<>();
            for (QuestionReponseRequestDTO qDto : request.getQuestions()) {
                if (qDto == null || qDto.getIntitule() == null || qDto.getIntitule().isBlank()) {
                    continue;
                }
                QuestionReponseEntity target = (!detached && qDto.getId() != null) ? byId.get(qDto.getId()) : null;
                if (target == null) {
                    target = new QuestionReponseEntity();
                    target.setId(UUID.randomUUID().toString());
                    target.setExercise(base);
                } else {
                    keptIds.add(target.getId());
                }
                target.setIntitule(qDto.getIntitule());
                target.setReponse(qDto.getReponse());
                target.setTypeQuestion(qDto.getTypeQuestion());
                target.setPoints(qDto.getPoints());

                // Remplacer les choix de réponses
                target.getChoixReponses().clear();
                if (qDto.getChoixReponses() != null) {
                    int idx = 1;
                    for (ChoixReponseDTO cDto : qDto.getChoixReponses()) {
                        ChoixReponseEntity c = new ChoixReponseEntity();
                        c.setId(UUID.randomUUID().toString());
                        c.setTexte(cDto.getTexte());
                        c.setEstCorrect(Boolean.TRUE.equals(cDto.getEstCorrect()));
                        c.setOrdreAffichage(cDto.getOrdreAffichage() != null ? cDto.getOrdreAffichage() : idx);
                        c.setQuestion(target);
                        target.getChoixReponses().add(c);
                        idx++;
                    }
                }

                // Synchroniser les médias (images et PDF uniquement)
                if (qDto.getMedias() != null) {
                    Set<String> keepMediaIds = qDto.getMedias().stream()
                            .map(Media::getId)
                            .filter(mid -> mid != null && !mid.isBlank() && !detached)
                            .collect(Collectors.toSet());
                    target.getMedias().removeIf(me -> !keepMediaIds.contains(me.getId()));
                    Set<String> existingMediaIds = target.getMedias().stream()
                            .map(MediaEntity::getId)
                            .collect(Collectors.toSet());
                    for (Media m : qDto.getMedias()) {
                        if (m == null) continue;
                        if (!detached && m.getId() != null && existingMediaIds.contains(m.getId())) {
                            continue;
                        }
                        String contentType = m.getContentType() != null ? m.getContentType() : "application/octet-stream";
                        if (!contentType.startsWith("image/") && !"application/pdf".equals(contentType)) {
                            throw new SchoolException(SchoolErrorCode.INVALID_INPUT,
                                    "Seules les images et les fichiers PDF peuvent être joints à une question");
                        }
                        MediaEntity me = new MediaEntity();
                        me.setId(UUID.randomUUID().toString());
                        me.setQuestion(target);
                        me.setBucketName(m.getBucketName() != null ? m.getBucketName() : "scholchat");
                        me.setContentType(contentType);
                        me.setMediaType(contentType.startsWith("image/") ? "IMAGE" : "DOCUMENT");
                        String fileName = (m.getFileName() != null && !m.getFileName().isBlank())
                                ? m.getFileName()
                                : "question-file-" + System.currentTimeMillis();
                        me.setFileName(fileName);
                        me.setFileSize(m.getFileSize() != null ? m.getFileSize() : 0L);
                        String filePath = (m.getFilePath() != null && !m.getFilePath().isBlank())
                                ? m.getFilePath()
                                : "questions/" + fileName;
                        me.setFilePath(filePath);
                        me.setOwnerId(ownerId);
                        me.setUploadedDate(LocalDateTime.now());
                        target.getMedias().add(me);
                    }
                }

                finalQuestions.add(questionRepo.save(target));
            }

            // Supprimer les questions retirées (uniquement sur une base non détachée, sans casser les médias partagés)
            if (!detached) {
                for (QuestionReponseEntity oldQ : currentQuestions) {
                    if (!keptIds.contains(oldQ.getId())) {
                        if (oldQ.getMedias() != null) {
                            for (MediaEntity me : oldQ.getMedias()) {
                                if (me.getFilePath() != null && mediaRepo.countByFilePath(me.getFilePath()) <= 1) {
                                    try {
                                        mediaService.deleteMedia(me.getFilePath());
                                    } catch (Exception ex) {
                                        log.warn("Impossible de supprimer le fichier S3 {}: {}", me.getFilePath(), ex.getMessage());
                                    }
                                }
                            }
                        }
                        questionRepo.delete(oldQ);
                    }
                }
            }
            base.setQuestions(finalQuestions);
        }

        // 5. Proposer la mise à jour aux élèves n'ayant pas encore soumis sur les programmations actives
        if (Boolean.TRUE.equals(request.getNotifierEleves())) {
            proposerMiseAJourProgrammationsActives(base);
        }

        return base;
    }

    private void proposerMiseAJourProgrammationsActives(ExerciseEntity base) {
        ExerciseProgrammerRepository epRepo = daoAccessorService.getRepository(ExerciseProgrammerRepository.class);
        ParticiperExoRepository participerRepo = daoAccessorService.getRepository(ParticiperExoRepository.class);
        AccederRepository accederRepo = daoAccessorService.getRepository(AccederRepository.class);

        Date now = new Date();
        List<ExerciseProgrammerEntity> actives = epRepo.findByBaseOrSourceExerciseId(base.getId()).stream()
                .filter(ep -> ep.getEtat() != EtatExercise.INACTIF)
                .filter(ep -> ep.getDateFinExoEffectif() == null || ep.getDateFinExoEffectif().after(now))
                .collect(Collectors.toList());

        if (actives.isEmpty()) {
            return;
        }

        ExerciseEntity newSnapshot = creerSnapshot(base);
        String profId = base.getRedacteur() != null ? base.getRedacteur().getId() : null;
        String profName = base.getRedacteur() != null
                ? ((base.getRedacteur().getPrenom() != null ? base.getRedacteur().getPrenom() : "") + " "
                + (base.getRedacteur().getNom() != null ? base.getRedacteur().getNom() : "")).trim()
                : "Votre professeur";

        for (ExerciseProgrammerEntity ep : actives) {
            // Figer toutes les participations existantes qui n'avaient pas encore d'exerciseSnapshotId
            List<ParticiperExoEntity> participations = participerRepo.findByExerciseProgrammerId(ep.getId());
            Set<String> dejaSoumis = new HashSet<>();
            for (ParticiperExoEntity p : participations) {
                if (p.getExerciseSnapshotId() == null && ep.getExercise() != null) {
                    p.setExerciseSnapshotId(ep.getExercise().getId());
                    participerRepo.save(p);
                }
                if (p.getEtatSoumission() != null && p.getEtatSoumission() != EtatSoumission.EN_COURS) {
                    dejaSoumis.add(p.getUtilisateur().getId());
                }
            }

            ep.setPendingExerciseId(newSnapshot.getId());
            ep.setDateDerniereModification(now);
            epRepo.save(ep);

            // Notifier uniquement les élèves des classes diffusées qui n'ont pas encore soumis
            Set<String> elevesANotifier = new HashSet<>();
            if (ep.getClassesDiffusees() != null) {
                for (ClassesEntity classe : ep.getClassesDiffusees()) {
                    for (String uid : accederRepo.findUserIdsByClasseId(classe.getId())) {
                        if (!dejaSoumis.contains(uid) && !uid.equals(profId)) {
                            elevesANotifier.add(uid);
                        }
                    }
                }
            }
            if (!elevesANotifier.isEmpty()) {
                try {
                    notificationService.createExerciseUpdatedNotification(
                            ep.getId(), base.getNom(), profId, profName, elevesANotifier);
                } catch (Exception e) {
                    log.error("Erreur lors de l'envoi des notifications de mise à jour d'exercice: {}", e.getMessage());
                }
            }
        }
    }
}
