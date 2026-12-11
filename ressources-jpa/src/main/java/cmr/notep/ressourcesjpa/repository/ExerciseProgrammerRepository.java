package cmr.notep.ressourcesjpa.repository;

import cmr.notep.modele.EtatExercise;
import cmr.notep.ressourcesjpa.dao.ExerciseProgrammerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface ExerciseProgrammerRepository extends JpaRepository<ExerciseProgrammerEntity, String> {
    List<ExerciseProgrammerEntity> findByProgrammeParId(String professeurId);
    List<ExerciseProgrammerEntity> findByEtat(EtatExercise etat);  // Utilise EtatExercise
    @Query("SELECT ep FROM ExerciseProgrammerEntity ep WHERE ep.programmePar.id = :professeurId AND ep.dateExoPrevue BETWEEN :startDate AND :endDate")
    List<ExerciseProgrammerEntity> findByProgrammeParAndDateRange(
            @Param("professeurId") String professeurId,
            @Param("startDate") Date startDate,
            @Param("endDate") Date endDate);
    @Query("SELECT ep FROM ExerciseProgrammerEntity ep JOIN ep.classesDiffusees c WHERE c.id = :classeId")
    List<ExerciseProgrammerEntity> findByClasseId(@Param("classeId") String classeId);
    
    @Query("SELECT ep FROM ExerciseProgrammerEntity ep WHERE ep.exercise.id = :exerciseId")
    List<ExerciseProgrammerEntity> findByExerciseId(@Param("exerciseId") String exerciseId);

    @Query("SELECT ep FROM ExerciseProgrammerEntity ep WHERE ep.baseExerciseId = :baseExerciseId OR ep.exercise.id = :baseExerciseId")
    List<ExerciseProgrammerEntity> findByBaseOrSourceExerciseId(@Param("baseExerciseId") String baseExerciseId);

    @Query("SELECT ep FROM ExerciseProgrammerEntity ep WHERE ep.pendingExerciseId = :exerciseId")
    List<ExerciseProgrammerEntity> findByPendingExerciseId(@Param("exerciseId") String exerciseId);
    
    @Query("SELECT ep FROM ExerciseProgrammerEntity ep WHERE ep.dateExoPrevue < :currentDate AND ep.etat = 'PUBLIE'")
    List<ExerciseProgrammerEntity> findExercisesToStart(@Param("currentDate") Date currentDate);

    /** Exercices programmés diffusés dans l'une des classes. */
    @Query(value = "SELECT DISTINCT epc.exercise_programmer_id FROM ressources.exercise_programmer_classes epc "
            + "WHERE epc.classe_id IN (:classeIds)", nativeQuery = true)
    List<String> findIdsDansClasses(@Param("classeIds") java.util.Collection<String> classeIds);

    /** Exercices (sources + instantanés acceptés/proposés) programmés dans l'une des classes. */
    @Query(value = "SELECT DISTINCT ex_id FROM ("
            + "SELECT ep.source_exercise_id AS ex_id FROM ressources.exercises_programmer ep "
            + "JOIN ressources.exercise_programmer_classes epc ON epc.exercise_programmer_id = ep.id "
            + "WHERE epc.classe_id IN (:classeIds) "
            + "UNION "
            + "SELECT ep.pending_exercise_id AS ex_id FROM ressources.exercises_programmer ep "
            + "JOIN ressources.exercise_programmer_classes epc ON epc.exercise_programmer_id = ep.id "
            + "WHERE epc.classe_id IN (:classeIds) AND ep.pending_exercise_id IS NOT NULL "
            + "UNION "
            + "SELECT ep.base_exercise_id AS ex_id FROM ressources.exercises_programmer ep "
            + "JOIN ressources.exercise_programmer_classes epc ON epc.exercise_programmer_id = ep.id "
            + "WHERE epc.classe_id IN (:classeIds) AND ep.base_exercise_id IS NOT NULL "
            + "UNION "
            + "SELECT pe.exercise_snapshot_id AS ex_id FROM ressources.participer_exo pe "
            + "JOIN ressources.exercise_programmer_classes epc ON epc.exercise_programmer_id = pe.exercise_programmer_id "
            + "WHERE epc.classe_id IN (:classeIds) AND pe.exercise_snapshot_id IS NOT NULL"
            + ") t WHERE ex_id IS NOT NULL", nativeQuery = true)
    List<String> findSourceExerciseIdsDansClasses(@Param("classeIds") java.util.Collection<String> classeIds);
}
