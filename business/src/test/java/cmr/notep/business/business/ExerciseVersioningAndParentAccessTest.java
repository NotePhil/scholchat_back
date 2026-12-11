package cmr.notep.business.business;

import cmr.notep.business.business.mappers.RepondreMapper;
import cmr.notep.business.config.BusinessConfig;
import cmr.notep.business.exceptions.SchoolException;
import cmr.notep.business.impl.RepondreService;
import cmr.notep.business.security.AccessControlService;
import cmr.notep.business.security.CurrentUserService;
import cmr.notep.business.security.UserSubtypeService;
import cmr.notep.business.services.MediaService;
import cmr.notep.business.services.NotificationService;
import cmr.notep.interfaces.dto.ChoixReponseDTO;
import cmr.notep.interfaces.dto.ExerciseCompleteUpdateDTO;
import cmr.notep.interfaces.dto.ParticipationExerciseResponseDTO;
import cmr.notep.interfaces.dto.QuestionReponseRequestDTO;
import cmr.notep.interfaces.dto.RepondreResponseDTO;
import cmr.notep.modele.EtatExercise;
import cmr.notep.modele.EtatSoumission;
import cmr.notep.modele.ListeNiveau;
import cmr.notep.modele.TypeQuestion;
import cmr.notep.ressourcesjpa.commun.DaoAccessorService;
import cmr.notep.ressourcesjpa.dao.*;
import cmr.notep.ressourcesjpa.repository.*;
import org.dozer.DozerBeanMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExerciseVersioningAndParentAccessTest {

    @Mock private DaoAccessorService daoAccessorService;
    @Mock private UserSubtypeService userSubtypeService;
    @Mock private NotificationService notificationService;
    @Mock private MediaService mediaService;

    @Mock private ExerciseRepository exerciseRepository;
    @Mock private ExerciseProgrammerRepository epRepository;
    @Mock private QuestionReponseRepository questionRepository;
    @Mock private RepondreRepository repondreRepository;
    @Mock private ParticiperExoRepository participerExoRepository;
    @Mock private AccederRepository accederRepository;
    @Mock private MatiereRepository matiereRepository;
    @Mock private MediaRepository mediaRepository;
    @Mock private UtilisateursRepository utilisateursRepository;

    @Mock private AccessControlService accessControl;
    @Mock private CurrentUserService currentUser;

    private ExerciseBusiness exerciseBusiness;
    private ParticipationExerciseBusiness participationBusiness;

    @BeforeAll
    static void initDozer() {
        if (BusinessConfig.dozerMapperBean == null) {
            BusinessConfig.dozerMapperBean = new DozerBeanMapper();
        }
    }

    @BeforeEach
    void setUp() {
        exerciseBusiness = new ExerciseBusiness(userSubtypeService, daoAccessorService, notificationService, mediaService);
        participationBusiness = new ParticipationExerciseBusiness(daoAccessorService, notificationService);

        lenient().when(daoAccessorService.getRepository(ExerciseRepository.class)).thenReturn(exerciseRepository);
        lenient().when(daoAccessorService.getRepository(ExerciseProgrammerRepository.class)).thenReturn(epRepository);
        lenient().when(daoAccessorService.getRepository(QuestionReponseRepository.class)).thenReturn(questionRepository);
        lenient().when(daoAccessorService.getRepository(RepondreRepository.class)).thenReturn(repondreRepository);
        lenient().when(daoAccessorService.getRepository(ParticiperExoRepository.class)).thenReturn(participerExoRepository);
        lenient().when(daoAccessorService.getRepository(AccederRepository.class)).thenReturn(accederRepository);
        lenient().when(daoAccessorService.getRepository(MatiereRepository.class)).thenReturn(matiereRepository);
        lenient().when(daoAccessorService.getRepository(MediaRepository.class)).thenReturn(mediaRepository);
        lenient().when(daoAccessorService.getRepository(UtilisateursRepository.class)).thenReturn(utilisateursRepository);
    }

    @Test
    void parentOfAdultChildReceivesChildAnswersWithResolvedQuestionId() throws Exception {
        UtilisateursEntity child = new UtilisateursEntity();
        child.setId("child-1");
        child.setNom("Dupont");
        child.setPrenom("Léo");

        ExerciseEntity ex = new ExerciseEntity();
        ex.setId("ex-1");
        ex.setNom("Maths");

        QuestionReponseEntity q = new QuestionReponseEntity();
        q.setId("q-1");
        q.setIntitule("2 + 2 ?");
        q.setExercise(ex);

        RepondreEntity entity = new RepondreEntity();
        entity.setId(new RepondreId("child-1", "q-1"));
        entity.setUtilisateur(child);
        entity.setQuestion(q);
        entity.setReponseUtilisateur("4");
        entity.setEstCorrecte(true);
        entity.setNote("2/2");

        when(repondreRepository.findByUtilisateurId("child-1")).thenReturn(List.of(entity));
        when(accessControl.classesLisiblesParParent("child-1")).thenReturn(Set.of("class-1"));
        when(accessControl.exercicesSourcesDesClasses(Set.of("class-1"))).thenReturn(Set.of("ex-1"));
        when(accessControl.exerciceDeQuestion("q-1")).thenReturn("ex-1");

        RepondreBusiness repondreBusiness = new RepondreBusiness(daoAccessorService, notificationService);
        RepondreService repondreService = new RepondreService(repondreBusiness, new RepondreMapper());
        Field acField = RepondreService.class.getDeclaredField("accessControl");
        acField.setAccessible(true);
        acField.set(repondreService, accessControl);
        Field cuField = RepondreService.class.getDeclaredField("currentUser");
        cuField.setAccessible(true);
        cuField.set(repondreService, currentUser);

        List<RepondreResponseDTO> result = repondreService.obtenirReponsesParUtilisateur("child-1");

        assertEquals(1, result.size());
        assertEquals("q-1", result.get(0).getQuestionId());
        assertEquals("4", result.get(0).getReponseUtilisateur());
        assertEquals(true, result.get(0).getEstCorrecte());
    }

    @Test
    void completeUpdateIsolatesLegacyProgrammationAndNotifiesOnlyUnsubmittedStudents() {
        UtilisateursEntity prof = new UtilisateursEntity();
        prof.setId("prof-1");
        prof.setPrenom("Marie");
        prof.setNom("Curie");

        ExerciseEntity base = new ExerciseEntity();
        base.setId("base-1");
        base.setNom("Ancien titre");
        base.setDescription("Description initiale");
        base.setNiveau(ListeNiveau.LYCEE);
        base.setRestriction("PRIVE");
        base.setEtat(EtatExercise.PUBLIE);
        base.setRedacteur(prof);
        base.setEstSnapshot(false);
        base.setVersion(1);

        QuestionReponseEntity oldQ = new QuestionReponseEntity();
        oldQ.setId("old-q-1");
        oldQ.setIntitule("Question 1");
        oldQ.setTypeQuestion(TypeQuestion.REPONSE_COURTE);
        oldQ.setReponse("42");
        oldQ.setExercise(base);
        base.setQuestions(new ArrayList<>(List.of(oldQ)));

        ClassesEntity cls = new ClassesEntity();
        cls.setId("class-1");
        cls.setNom("Terminale A");

        ExerciseProgrammerEntity legacyEp = new ExerciseProgrammerEntity();
        legacyEp.setId("ep-1");
        legacyEp.setExercise(base);
        legacyEp.setEtat(EtatExercise.ACTIF);
        legacyEp.setDateFinExoEffectif(new Date(System.currentTimeMillis() + 3600_000));
        legacyEp.setClassesDiffusees(new ArrayList<>(List.of(cls)));

        UtilisateursEntity submittedStudent = new UtilisateursEntity();
        submittedStudent.setId("student-submitted");
        ParticiperExoEntity submittedPart = new ParticiperExoEntity();
        submittedPart.setId(new ParticiperExoId("student-submitted", "ep-1"));
        submittedPart.setUtilisateur(submittedStudent);
        submittedPart.setExerciseProgrammer(legacyEp);
        submittedPart.setEtatSoumission(EtatSoumission.CORRIGE);

        when(exerciseRepository.findById("base-1")).thenReturn(Optional.of(base));
        when(exerciseRepository.save(any(ExerciseEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionRepository.save(any(QuestionReponseEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(epRepository.save(any(ExerciseProgrammerEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(participerExoRepository.save(any(ParticiperExoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        when(epRepository.findByExerciseId("base-1")).thenReturn(List.of(legacyEp));
        when(epRepository.findByBaseOrSourceExerciseId("base-1")).thenReturn(List.of(legacyEp));
        when(repondreRepository.findByExerciseId("base-1")).thenReturn(List.of(new RepondreEntity()));
        when(questionRepository.findByExerciseId("base-1")).thenReturn(List.of(oldQ));
        when(participerExoRepository.findByExerciseProgrammerId("ep-1")).thenReturn(List.of(submittedPart));
        when(accederRepository.findUserIdsByClasseId("class-1"))
                .thenReturn(List.of("student-submitted", "student-pending", "prof-1"));

        ExerciseCompleteUpdateDTO dto = ExerciseCompleteUpdateDTO.builder()
                .nom("Nouveau titre")
                .description("Description mise à jour")
                .niveau(ListeNiveau.LYCEE)
                .restriction("PUBLIC")
                .notifierEleves(true)
                .questions(List.of(
                        QuestionReponseRequestDTO.builder()
                                .id("old-q-1")
                                .intitule("Question 1 modifiée")
                                .typeQuestion(TypeQuestion.REPONSE_COURTE)
                                .reponse("42")
                                .points(2)
                                .build(),
                        QuestionReponseRequestDTO.builder()
                                .intitule("Nouvelle question 2")
                                .typeQuestion(TypeQuestion.QCM)
                                .points(3)
                                .choixReponses(List.of(
                                        ChoixReponseDTO.builder().texte("Oui").estCorrect(true).ordreAffichage(1).build(),
                                        ChoixReponseDTO.builder().texte("Non").estCorrect(false).ordreAffichage(2).build()
                                ))
                                .build()
                ))
                .build();

        ExerciseEntity updated = exerciseBusiness.mettreAJourExerciseComplet("base-1", dto);

        assertEquals("Nouveau titre", updated.getNom());
        assertEquals(2, updated.getVersion());
        assertEquals(2, updated.getQuestions().size());
        // Legacy programmation was moved to a frozen snapshot (not base-1), keeping oldQ's ID intact!
        assertNotEquals("base-1", legacyEp.getExercise().getId());
        assertTrue(Boolean.TRUE.equals(legacyEp.getExercise().getEstSnapshot()));
        assertEquals("base-1", legacyEp.getBaseExerciseId());
        assertEquals(legacyEp.getExercise().getId(), oldQ.getExercise().getId());
        // Submitted student's participation was pinned to the frozen snapshot
        assertEquals(legacyEp.getExercise().getId(), submittedPart.getExerciseSnapshotId());
        // Pending exercise snapshot was published for unsubmitted students
        assertNotNull(legacyEp.getPendingExerciseId());
        assertNotEquals(legacyEp.getExercise().getId(), legacyEp.getPendingExerciseId());

        // Only student-pending is notified (neither student-submitted nor prof-1)
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> notifiedCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(notificationService).createExerciseUpdatedNotification(
                eq("ep-1"), eq("Nouveau titre"), eq("prof-1"), eq("Marie Curie"), notifiedCaptor.capture());
        assertEquals(Set.of("student-pending"), new HashSet<>(notifiedCaptor.getValue()));
    }

    @Test
    void acceptUpdateSwitchesUnsubmittedStudentAndBlocksSubmittedStudent() {
        UtilisateursEntity student = new UtilisateursEntity();
        student.setId("stu-1");
        student.setNom("Test");
        student.setPrenom("Alice");

        ExerciseEntity snap1 = new ExerciseEntity();
        snap1.setId("snap-1");
        snap1.setNom("Exo");

        ExerciseProgrammerEntity ep = new ExerciseProgrammerEntity();
        ep.setId("ep-1");
        ep.setExercise(snap1);
        ep.setPendingExerciseId("snap-2");
        ep.setDateFinExoEffectif(new Date(System.currentTimeMillis() + 3600_000));

        when(utilisateursRepository.findById("stu-1")).thenReturn(Optional.of(student));
        when(epRepository.findById("ep-1")).thenReturn(Optional.of(ep));
        when(participerExoRepository.findByUtilisateurIdAndExerciseProgrammerId("stu-1", "ep-1"))
                .thenReturn(Optional.empty());
        when(participerExoRepository.save(any(ParticiperExoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        ParticipationExerciseResponseDTO accepted = participationBusiness.accepterMiseAJourExercise("ep-1", "stu-1");
        assertEquals("snap-2", accepted.getExerciseSnapshotId());
        assertEquals(EtatSoumission.EN_COURS, accepted.getEtatSoumission());

        // Now verify submitted student cannot overwrite their submitted snapshot
        ParticiperExoEntity submitted = new ParticiperExoEntity();
        submitted.setId(new ParticiperExoId("stu-1", "ep-1"));
        submitted.setUtilisateur(student);
        submitted.setExerciseProgrammer(ep);
        submitted.setEtatSoumission(EtatSoumission.SOUMIS);
        submitted.setExerciseSnapshotId("snap-1");
        when(participerExoRepository.findByUtilisateurIdAndExerciseProgrammerId("stu-1", "ep-1"))
                .thenReturn(Optional.of(submitted));

        assertThrows(SchoolException.class, () -> participationBusiness.accepterMiseAJourExercise("ep-1", "stu-1"));
    }
}
