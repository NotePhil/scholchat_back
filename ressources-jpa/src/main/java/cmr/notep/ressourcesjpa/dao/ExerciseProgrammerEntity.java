package cmr.notep.ressourcesjpa.dao;

import cmr.notep.modele.EtatExercise;
import cmr.notep.modele.TypeAssignation;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "exercises_programmer", schema = "ressources")
public class ExerciseProgrammerEntity {

    @Id
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_exercise_id", nullable = false)
    private ExerciseEntity exercise;

    @Enumerated(EnumType.STRING)
    @Column(name = "etat_exercise_programmer")
    private EtatExercise etat;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_assignation", nullable = false)
    private TypeAssignation typeAssignation;

    @Column(name = "date_exo_prevue", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date dateExoPrevue;

    @Column(name = "date_debut_exo_effectif", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date dateDebutExoEffectif;

    @Column(name = "date_fin_exo_effectif", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date dateFinExoEffectif;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "programme_par_id", nullable = false)
    private UtilisateursEntity programmePar;

    /** Cours auquel l'exercice est rattaché (programmé dans la classe) ; NULL seulement sur d'anciennes lignes (ignorées). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cours_id")
    private CoursEntity cours;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "exercise_programmer_classes", schema = "ressources",
            joinColumns = @JoinColumn(name = "exercise_programmer_id"),
            inverseJoinColumns = @JoinColumn(name = "classe_id"))
    private List<ClassesEntity> classesDiffusees = new ArrayList<>();

    @OneToMany(mappedBy = "exerciseProgrammer", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ParticiperExoEntity> participants = new ArrayList<>();

    /** Identifiant de l'exercice de base dans la bibliothèque (même lorsque source_exercise_id est un instantané). */
    @Column(name = "base_exercise_id")
    private String baseExerciseId;

    /** Nouvel instantané disponible si l'exercice de base a été modifié après programmation. */
    @Column(name = "pending_exercise_id")
    private String pendingExerciseId;

    /** Date de la dernière mise à jour proposée aux élèves n'ayant pas encore soumis. */
    @Column(name = "date_derniere_modification")
    @Temporal(TemporalType.TIMESTAMP)
    private Date dateDerniereModification;
}