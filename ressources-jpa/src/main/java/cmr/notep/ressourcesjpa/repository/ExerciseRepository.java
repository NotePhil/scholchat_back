package cmr.notep.ressourcesjpa.repository;

import cmr.notep.modele.EtatExercise; // Changez de EtatCours à EtatExercise
import cmr.notep.modele.ListeNiveau;
import cmr.notep.ressourcesjpa.dao.ExerciseEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExerciseRepository extends JpaRepository<ExerciseEntity, String> {
    @Query("SELECT e FROM ExerciseEntity e WHERE e.redacteur.id = :professeurId AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findByRedacteurId(@Param("professeurId") String professeurId);

    @Query("SELECT e FROM ExerciseEntity e WHERE e.niveau = :niveau AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findByNiveau(@Param("niveau") ListeNiveau niveau);

    @Query("SELECT e FROM ExerciseEntity e WHERE e.restriction = :restriction AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findByRestriction(@Param("restriction") String restriction);

    @Query("SELECT e FROM ExerciseEntity e WHERE e.etat = :etat AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findByEtat(@Param("etat") EtatExercise etat);

    @Query("SELECT e FROM ExerciseEntity e WHERE (e.restriction = 'PUBLIC' OR e.redacteur.id = :userId) AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findAccessibleExercises(@Param("userId") String userId);

    @Query("SELECT e FROM ExerciseEntity e JOIN e.coursLies c WHERE c.id = :coursId AND (e.estSnapshot = false OR e.estSnapshot IS NULL)")
    List<ExerciseEntity> findByCoursId(@Param("coursId") String coursId);
}