package cmr.notep.business.business;

import cmr.notep.business.security.UserSubtypeService;


import cmr.notep.business.exceptions.SchoolException;
import cmr.notep.business.exceptions.enums.SchoolErrorCode;
import cmr.notep.business.services.AccessConfirmationEmailService;
import cmr.notep.business.services.AccessRejectionEmailService;
import cmr.notep.business.services.MailServiceInterface;
import cmr.notep.business.services.NotificationService;
import cmr.notep.interfaces.modeles.*;
import cmr.notep.modele.EtatClasse;
import cmr.notep.modele.EtatDemandeAcces;
import cmr.notep.modele.EtatUtilisateur;
import cmr.notep.ressourcesjpa.commun.DaoAccessorService;
import cmr.notep.ressourcesjpa.dao.*;
import cmr.notep.ressourcesjpa.repository.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static cmr.notep.business.config.BusinessConfig.dozerMapperBean;

@Component
@Slf4j
@Transactional
public class AccederBusiness {

    private final DaoAccessorService daoAccessorService;
    private final AccessConfirmationEmailService accessConfirmationEmailService;
    private final AccessRejectionEmailService accessRejectionEmailService;
    private final MailServiceInterface mailService;
    private final NotificationService notificationService;
    private final UserSubtypeService userSubtypeService;

    @org.springframework.beans.factory.annotation.Autowired
    private cmr.notep.business.services.InscriptionClasseService inscriptionClasseService;

    @org.springframework.beans.factory.annotation.Autowired
    private cmr.notep.business.services.CapaciteClasseService capaciteClasseService;

    @org.springframework.beans.factory.annotation.Autowired
    private cmr.notep.business.services.EmailTemplateService emailTemplateService;

    @org.springframework.beans.factory.annotation.Autowired
    private cmr.notep.business.services.InscriptionClasseEmailService inscriptionClasseEmailService;

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private cmr.notep.business.services.InscriptionParentService inscriptionParentService;

    public AccederBusiness(DaoAccessorService daoAccessorService,
                           AccessConfirmationEmailService accessConfirmationEmailService,
                           AccessRejectionEmailService accessRejectionEmailService,
                           MailServiceInterface mailService,
                           NotificationService notificationService,
                           UserSubtypeService userSubtypeService) {
        this.userSubtypeService = userSubtypeService;
        this.daoAccessorService = daoAccessorService;
        this.accessConfirmationEmailService = accessConfirmationEmailService;
        this.accessRejectionEmailService = accessRejectionEmailService;
        this.mailService = mailService;
        this.notificationService = notificationService;
    }

    public static final String PROFIL_ELEVE = "ELEVE";
    public static final String PROFIL_PARENT = "PARENT";
    public static final String PROFIL_PROFESSEUR = "PROFESSEUR";

    @org.springframework.beans.factory.annotation.Autowired
    private cmr.notep.business.security.ProfesseurVerificationService professeurVerificationService;

    /** ELEVE / PARENT / PROFESSEUR à partir d'un libellé de profil ou de rôle (STUDENT, ROLE_PROFESSOR…), sinon null. */
    public static String normaliserProfil(String profil) {
        if (profil == null || profil.isBlank()) return null;
        return switch (profil.trim().toUpperCase(Locale.ROOT).replaceFirst("^ROLE_", "")) {
            case "ELEVE", "STUDENT" -> PROFIL_ELEVE;
            case "PARENT" -> PROFIL_PARENT;
            case "PROFESSEUR", "PROFESSOR", "ENSEIGNANT", "TEACHER" -> PROFIL_PROFESSEUR;
            default -> null;
        };
    }

    /**
     * Profil d'une demande : celui de la session du demandeur (profil actif), jamais déduit des autres profils
     * du compte. Sans profil de session exploitable (ancien client, gestionnaire…) on retombe sur le type du compte.
     */
    private String resoudreProfil(String utilisateurId, boolean estParent, String profilDemande) {
        if (estParent) return PROFIL_PARENT;
        String profil = normaliserProfil(profilDemande);
        // Un profil demandé que le compte ne possède pas (ex. répétiteur, que les clients rangent avec les
        // professeurs) est ignoré : on retombe sur le type du compte.
        if (PROFIL_PROFESSEUR.equals(profil) && !userSubtypeService.isProfesseur(utilisateurId)) profil = null;
        if (PROFIL_ELEVE.equals(profil) && !userSubtypeService.isEleve(utilisateurId)
                && (userSubtypeService.isRepetiteur(utilisateurId) || userSubtypeService.isGestionnaire(utilisateurId))) {
            profil = null;
        }
        if (profil != null) return profil;
        if (userSubtypeService.isProfesseur(utilisateurId) && professeurVerificationService.isValide(utilisateurId)) {
            return PROFIL_PROFESSEUR;
        }
        if (userSubtypeService.isEleve(utilisateurId)) return PROFIL_ELEVE;
        if (userSubtypeService.isParent(utilisateurId)) return PROFIL_PARENT;
        // Répétiteur, gestionnaire… : pas de profil de classe, le rôle affiché reste le type du compte
        return userSubtypeService.isRepetiteur(utilisateurId) || userSubtypeService.isGestionnaire(utilisateurId)
                ? null : PROFIL_ELEVE;
    }

    /** Profil d'une demande enregistrée ; anciennes demandes (sans profil) : déduit comme avant du compte. */
    private String profilDeDemande(DemandeAccesEntity demande) {
        if (demande.isEstParent()) return PROFIL_PARENT;
        String profil = normaliserProfil(demande.getProfil());
        if (profil != null) return profil;
        String id = demande.getUtilisateur().getId();
        if (userSubtypeService.isProfesseur(id)) return PROFIL_PROFESSEUR;
        if (userSubtypeService.isEleve(id)) return PROFIL_ELEVE;
        if (userSubtypeService.isParent(id)) return PROFIL_PARENT;
        return userSubtypeService.isRepetiteur(id) || userSubtypeService.isGestionnaire(id) ? null : PROFIL_ELEVE;
    }

    /** Rôle d'un membre DANS la classe : profil de son accès, sinon (accès ancien) type global du compte. */
    private String profilDansClasse(AccederEntity acces) {
        String profil = normaliserProfil(acces.getProfil());
        if (profil != null) return profil;
        String type = userSubtypeService.typeUtilisateur(acces.getUtilisateurId());
        return type == null || "GESTIONNAIRE".equals(type) ? "UTILISATEUR" : type;
    }

    public void demanderAcces(String utilisateurId, String classeId, String codeActivation, boolean estParent, String eleveAssocieId) throws SchoolException {
        demanderAcces(utilisateurId, classeId, codeActivation, estParent, eleveAssocieId, null);
    }

    public void demanderAcces(String utilisateurId, String classeId, String codeActivation, boolean estParent,
                              String eleveAssocieId, String profilDemande) throws SchoolException {
        log.info("Demande d'accès de l'utilisateur {} à la classe {} (Parent: {}, Enfant: {}, Profil: {})",
                utilisateurId, classeId, estParent, eleveAssocieId, profilDemande);

        String profil = resoudreProfil(utilisateurId, estParent, profilDemande);
        if (PROFIL_PROFESSEUR.equals(profil)) {
            if (!userSubtypeService.isProfesseur(utilisateurId)) {
                throw new SchoolException(SchoolErrorCode.INVALID_OPERATION,
                        "Votre compte n'a pas de profil professeur.");
            }
            if (!professeurVerificationService.isValide(utilisateurId)) {
                throw new SchoolException(SchoolErrorCode.INVALID_OPERATION,
                        "Votre profil professeur n'est pas encore validé : vous ne pouvez pas rejoindre une classe "
                                + "en tant que professeur pour le moment.");
            }
        }

        // Check if class exists and is active
        ClassesEntity classe = daoAccessorService.getRepository(ClassesRepository.class)
                .findById(classeId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable"));

        if (classe.isExpireParOffre()) {
            throw new SchoolException(SchoolErrorCode.ABONNEMENT_EXPIRE,
                    "Cette classe n'est plus accessible : son offre a expiré. Votre demande d'accès est bloquée " +
                            "tant que le professeur/modérateur n'a pas renouvelé l'offre de cette classe.");
        }

        if (classe.getEtat() != EtatClasse.ACTIF) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "Seules les classes ACTIF peuvent être accessibles");
        }

        // For classes WITHOUT "accès majeur" (minor classes): only professors and parents may enroll
        if (!classe.isAccesMajeur()) {
            // Rôles lus dans les tables filles : pour un compte multi-rôles (parent ET professeur),
            // le sous-type chargé par Hibernate est arbitraire.
            boolean isProfesseur = PROFIL_PROFESSEUR.equals(profil);
            boolean isParentUser  = estParent && userSubtypeService.isParent(utilisateurId);
            if (!isProfesseur && !isParentUser) {
                throw new SchoolException(SchoolErrorCode.INVALID_OPERATION,
                        "Cette classe est réservée aux mineurs. L'accès se fait via le compte parent.");
            }
        }

        // Check if activation code matches
        if (!classe.getCodeActivation().equals(codeActivation)) {
            throw new SchoolException(SchoolErrorCode.INVALID_CODE,
                    "Code d'activation invalide");
        }

        // Check if user exists
        UtilisateursEntity utilisateur = daoAccessorService.getRepository(UtilisateursRepository.class)
                .findById(utilisateurId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Utilisateur introuvable"));

        // Demande d'un parent pour son enfant : c'est l'accès de l'ENFANT qui compte (le parent peut déjà être
        // membre de la classe, ex. compte parent inscrit avec le code de la classe, ou un autre enfant inscrit).
        boolean pourEnfant = estParent && eleveAssocieId != null && !eleveAssocieId.isBlank();
        String beneficiaireId = pourEnfant ? eleveAssocieId : utilisateurId;

        // Restriction « Élèves max » de l'offre : demande pour un élève (ou un enfant) refusée si la classe est complète
        if (eleveBeneficiaire(utilisateurId, profil, eleveAssocieId) != null
                && !daoAccessorService.getRepository(AccederRepository.class).existsByUtilisateurIdAndClasseId(beneficiaireId, classeId)) {
            capaciteClasseService.verifierPlacePourDemande(classe);
        }

        // Check if access already exists. Exception : un membre (entré comme élève ou parent) qui possède un profil
        // professeur validé peut demander l'accès EN TANT QUE PROFESSEUR pour obtenir le droit de publier.
        if (daoAccessorService.getRepository(AccederRepository.class)
                .existsByUtilisateurIdAndClasseId(beneficiaireId, classeId)) {
            boolean demandeDroitProfesseur = !pourEnfant && PROFIL_PROFESSEUR.equals(profil)
                    && !daoAccessorService.getRepository(DroitPublicationRepository.class)
                            .existsByUtilisateurIdAndClasseId(utilisateurId, classeId);
            if (!demandeDroitProfesseur) {
                throw new SchoolException(SchoolErrorCode.ALREADY_EXISTS,
                        pourEnfant ? "Cet enfant a déjà accès à cette classe" : "L'utilisateur a déjà accès à cette classe");
            }
        }

        // Demandes précédentes de ce demandeur pour cette classe ET ce bénéficiaire (enfant ou lui-même)
        List<DemandeAccesEntity> demandesPrecedentes = daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findAllByUtilisateurIdAndClasseId(utilisateurId, classeId).stream()
                .filter(d -> Objects.equals(pourEnfant ? eleveAssocieId : null,
                        d.getEleveAssocieId() == null || d.getEleveAssocieId().isBlank() ? null : d.getEleveAssocieId()))
                .collect(Collectors.toList());

        // Check if there's already a pending request
        if (demandesPrecedentes.stream().anyMatch(d -> d.getEtat() == EtatDemandeAcces.EN_ATTENTE)) {
            throw new SchoolException(SchoolErrorCode.ALREADY_EXISTS,
                    "Une demande d'accès est déjà en attente pour cette classe");
        }

        // Delete any previous rejected request so the new one starts clean
        demandesPrecedentes.stream()
                .filter(d -> d.getEtat() == EtatDemandeAcces.REJETEE)
                .forEach(d -> daoAccessorService.getRepository(DemandeAccesRepository.class).delete(d));

        // Create new access request (pending moderator approval)
        // Note: accesMajeur only means the student can self-register;
        // the professor still needs to approve the request.
        DemandeAccesEntity demande = new DemandeAccesEntity();
        demande.setId(UUID.randomUUID().toString());
        demande.setUtilisateur(utilisateur);
        demande.setClasse(classe);
        demande.setCodeActivation(codeActivation);
        demande.setDateDemande(new Date());
        demande.setEtat(EtatDemandeAcces.EN_ATTENTE);
        demande.setEstParent(estParent);
        demande.setEleveAssocieId(eleveAssocieId);
        demande.setProfil(profil);

        daoAccessorService.getRepository(DemandeAccesRepository.class).save(demande);
        log.info("Demande d'accès créée avec succès");

        // Demande pour un enfant : le modérateur doit savoir pour quel enfant (« X demande l'accès pour son enfant Y »)
        String enfantNom = pourEnfant ? inscriptionParentService.nomEnfant(eleveAssocieId) : null;

        // Send in-app notifications to student, moderator, and admins
        try {
            String studentName = utilisateur.getPrenom() + " " + utilisateur.getNom();
            if (pourEnfant) {
                notificationService.createChildAccessRequestNotification(classeId, classe.getNom(), utilisateurId,
                        studentName, enfantNom);
            } else {
                notificationService.createAccessRequestNotification(classeId, classe.getNom(), utilisateurId, studentName);
            }
        } catch (Exception e) {
            log.error("Erreur lors de la création des notifications: {}", e.getMessage());
        }

        // Envoyer une notification au modérateur
        if (classe.getModerator() != null) {
            try {
                Utilisateurs moderateur = dozerMapperBean.map(classe.getModerator(), Utilisateurs.class);
                Classes classeDto = dozerMapperBean.map(classe, Classes.class);
                Utilisateurs demandeur = dozerMapperBean.map(utilisateur, Utilisateurs.class);

                // Créer le contenu de l'email (gabarit aux couleurs de ScholChat)
                String subject = pourEnfant
                        ? "Nouvelle demande d'accès pour " + enfantNom + " à votre classe " + classe.getNom()
                        : "Nouvelle demande d'accès à votre classe " + classe.getNom();
                String content = emailTemplateService.generateNotificationGeneriqueEmail(
                        "Nouvelle demande d'accès",
                        List.of("Bonjour " + (moderateur.getPrenom() == null ? "" : moderateur.getPrenom()) + ",",
                                pourEnfant
                                        ? demandeur.getPrenom() + " " + demandeur.getNom() + " demande l'accès pour son enfant "
                                                + enfantNom + " à votre classe " + classe.getNom() + "."
                                        : demandeur.getPrenom() + " " + demandeur.getNom() + " a demandé l'accès à votre classe "
                                                + classe.getNom() + ".",
                                "Veuillez traiter cette demande depuis votre interface modérateur."),
                        null);

                // Envoi asynchrone après commit : la demande d'accès répond sans attendre le serveur SMTP
                String emailModerateur = moderateur.getEmail();
                cmr.notep.business.services.InscriptionClasseService.apresCommit(
                        () -> inscriptionClasseEmailService.envoyerHtml(emailModerateur, subject, content));
                log.info("Notification programmée pour le modérateur {}", emailModerateur);
            } catch (Exception e) {
                log.error("Erreur lors de l'envoi de la notification au modérateur: {}", e.getMessage());
            }
        }
    }
    public List<DemandeAccesDto> obtenirDemandesAccesPourModerateur(String moderateurId) throws SchoolException {
        log.info("Obtenir toutes les demandes d'accès pour les classes modérées par {}", moderateurId);

        // Vérifier si l'utilisateur est un professeur
        if (!daoAccessorService.getRepository(UtilisateursRepository.class).existsById(moderateurId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Utilisateur introuvable");
        }

        if (!userSubtypeService.isProfesseur(moderateurId)) {
            throw new SchoolException(SchoolErrorCode.INVALID_OPERATION,
                    "Seuls les professeurs peuvent être modérateurs de classe");
        }

        // Récupérer les classes modérées par ce professeur
        List<ClassesEntity> classesModerees = daoAccessorService.getRepository(ClassesRepository.class)
                .findByModeratorId(moderateurId);
        if (classesModerees == null || classesModerees.isEmpty()) {
            return Collections.emptyList();
        }

        // Récupérer les demandes pour ces classes
        List<String> classeIds = classesModerees.stream().map(ClassesEntity::getId).collect(Collectors.toList());

        return daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findByClasseIdInAndEtat(classeIds, EtatDemandeAcces.EN_ATTENTE)
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }


    public void validerDemandeAcces(String demandeId) throws SchoolException {
        DemandeAccesEntity demande = daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findById(demandeId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Demande non trouvée"));

        if (demande.getEtat() != EtatDemandeAcces.EN_ATTENTE) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "La demande n'est pas en état EN_ATTENTE");
        }

        // Restriction « Élèves max » de l'offre, AVANT tout effet de bord (activation du compte, rôles…)
        String profil = profilDeDemande(demande);
        String eleveConcerne = eleveBeneficiaire(demande.getUtilisateur().getId(), profil,
                demande.getEleveAssocieId());
        if (eleveConcerne != null) {
            capaciteClasseService.verifierPlacePourApprobation(demande.getClasse(), eleveConcerne);
        }

        // 0. Compte créé par l'inscription avec code de classe (parent / élève majeur) jamais approuvé :
        //    mot de passe temporaire, activation du compte, e-mail des identifiants.
        boolean compteActive = inscriptionClasseService.activerSiInscriptionClasse(demande.getUtilisateur(), demande.getClasse());
        //    Profil élève demandé par un compte existant (ajout de profil + code de classe) : rôle activé.
        // (demande antérieure à la colonne profil : le rôle élève en attente d'activation fait foi)
        boolean demandeProfilEleve = (PROFIL_ELEVE.equals(profil) || (demande.getProfil() == null && !demande.isEstParent()))
                && inscriptionClasseService.activerRoleEleveSiDemande(demande.getUtilisateur(), demande.getClasse());
        if (demandeProfilEleve && demande.getProfil() == null) {
            profil = PROFIL_ELEVE;
        }

        // 1. Accorder l'accès principal, sous le profil de la demande
        accorderAcces(demande.getUtilisateur().getId(), demande.getClasse().getId(), profil);

        // 2. Droits de publication : uniquement pour une demande faite EN TANT QUE PROFESSEUR par un professeur
        //    validé. Un compte multi-profils qui rejoint la classe comme élève ou parent reste élève ou parent
        //    dans cette classe, même s'il est professeur par ailleurs.
        if (PROFIL_PROFESSEUR.equals(profil) && !demandeProfilEleve
                && userSubtypeService.isProfesseur(demande.getUtilisateur().getId())
                && professeurVerificationService.isValide(demande.getUtilisateur().getId())) {
            accorderDroitPublication(demande.getUtilisateur().getId(), demande.getClasse().getId());
        }

        String eleveId = null;

        // 3. Gestion des demandes parent
        if (demande.isEstParent()) {
            eleveId = demande.getEleveAssocieId();
            if (eleveId != null) {
                // a. Accorder l'accès à l'élève
                accorderAcces(eleveId, demande.getClasse().getId(), PROFIL_ELEVE);

                // b. Créer la relation parent-élève
                creerRelationParentEleve(demande.getUtilisateur().getId(), eleveId);
            }
        } else if (PROFIL_ELEVE.equals(profil) && userSubtypeService.isEleve(demande.getUtilisateur().getId())) {
            eleveId = demande.getUtilisateur().getId();
        }

        // 3. Mise à jour statut élève
        if (eleveId != null) {
            mettreAJourStatutEleve(eleveId, EtatUtilisateur.ACTIVE);
        }

        // 4. Auto-approve linked parent requests when student is approved
        final String finalEleveId = eleveId;
        final String classeId = demande.getClasse().getId();
        if (!demande.isEstParent() && finalEleveId != null) {
            try {
                List<DemandeAccesEntity> linkedParentRequests = daoAccessorService
                        .getRepository(DemandeAccesRepository.class)
                        .findByClasseIdInAndEtat(List.of(classeId), EtatDemandeAcces.EN_ATTENTE).stream()
                        .filter(d -> d.getEtat() == EtatDemandeAcces.EN_ATTENTE
                                && d.isEstParent()
                                && finalEleveId.equals(d.getEleveAssocieId())
                                && classeId.equals(d.getClasse().getId()))
                        .collect(Collectors.toList());

                for (DemandeAccesEntity parentDemande : linkedParentRequests) {
                    accorderAcces(parentDemande.getUtilisateur().getId(), parentDemande.getClasse().getId(), PROFIL_PARENT);
                    creerRelationParentEleve(parentDemande.getUtilisateur().getId(), finalEleveId);
                    finaliserDemande(parentDemande);
                    // Le parent est prévenu comme pour une demande pour enfant approuvée (notification + e-mail)
                    inscriptionParentService.notifierEnfantAccepte(parentDemande);
                    log.info("Auto-approved parent access for {} linked to student {}",
                            parentDemande.getUtilisateur().getId(), finalEleveId);
                }
            } catch (Exception e) {
                log.warn("Could not auto-approve linked parent requests: {}", e.getMessage());
            }
        }

        // 5. Finaliser la demande
        finaliserDemande(demande);

        // 5. Demande d'un parent pour son enfant : notification CHILD_ACCESS_APPROVED + e-mail au parent
        //    (le parent a déjà ses identifiants ; il a reçu l'accès à la classe à l'étape 1).
        if (cmr.notep.business.services.InscriptionParentService.estDemandePourEnfant(demande)) {
            inscriptionParentService.notifierEnfantAccepte(demande);
            return;
        }

        // 6. Compte déjà actif (élève majeur, parent pour lui-même, professeur…) : aucun e-mail n'a été envoyé
        //    (ni identifiants, ni profil élève) -> e-mail « Votre demande d'accès … a été acceptée » (après commit).
        if (!compteActive && !demandeProfilEleve) {
            inscriptionClasseService.notifierAccesAccorde(demande.getUtilisateur(), demande.getClasse(),
                    demande.isEstParent());
        }

        // 7. Send approval notification to the student
        try {
            String moderatorName = demande.getClasse().getModerator() != null
                    ? demande.getClasse().getModerator().getPrenom() + " " + demande.getClasse().getModerator().getNom()
                    : "Modérateur";
            String moderatorId = demande.getClasse().getModerator() != null
                    ? demande.getClasse().getModerator().getId() : null;
            notificationService.createAccessApprovedNotification(
                    demande.getClasse().getId(),
                    demande.getClasse().getNom(),
                    demande.getUtilisateur().getId(),
                    moderatorId,
                    moderatorName
            );
        } catch (Exception e) {
            log.error("Erreur lors de la notification d'approbation: {}", e.getMessage());
        }
    }
    /**
     * Élève qui deviendrait membre de la classe par cette demande (compte pour la restriction « Élèves max ») :
     * l'enfant d'une demande parent, ou le demandeur lui-même s'il ne demande pas au titre de parent et n'est pas
     * un professeur (un professeur qui rejoint une classe ne compte pas, sauf s'il a aussi un profil élève).
     * Null pour la demande d'un parent pour lui-même ou d'un professeur.
     */
    private String eleveBeneficiaire(String utilisateurId, String profil, String eleveAssocieId) {
        if (PROFIL_PARENT.equals(profil)) {
            return eleveAssocieId != null && !eleveAssocieId.isBlank() ? eleveAssocieId : null;
        }
        // Sans profil de classe (répétiteur…) : compté comme avant, c'est-à-dire comme un non-professeur
        return profil == null || PROFIL_ELEVE.equals(profil) ? utilisateurId : null;
    }

    /**
     * Crée l'accès sous ce profil. Accès déjà présent : seul le passage à PROFESSEUR (demande « en tant que
     * professeur » d'un membre) change le profil ; un accès n'est jamais rétrogradé par une autre demande.
     */
    private void accorderAcces(String utilisateurId, String classeId, String profil) {
        AccederRepository repo = daoAccessorService.getRepository(AccederRepository.class);
        AccederEntity existant = repo.findByUtilisateurIdAndClasseId(utilisateurId, classeId).orElse(null);
        if (existant == null) {
            AccederEntity acces = new AccederEntity();
            acces.setUtilisateurId(utilisateurId);
            acces.setClasseId(classeId);
            acces.setDateAcces(new Date());
            acces.setProfil(profil);
            repo.save(acces);
        } else if (PROFIL_PROFESSEUR.equals(profil) && !PROFIL_PROFESSEUR.equals(existant.getProfil())) {
            existant.setProfil(PROFIL_PROFESSEUR);
            repo.save(existant);
        } else if (existant.getProfil() == null && profil != null
                && !daoAccessorService.getRepository(DroitPublicationRepository.class)
                        .existsByUtilisateurIdAndClasseId(utilisateurId, classeId)) {
            existant.setProfil(profil);
            repo.save(existant);
        }
    }
    private void accorderDroitPublication(String utilisateurId, String classeId) {
        if (!daoAccessorService.getRepository(DroitPublicationRepository.class)
                .existsByUtilisateurIdAndClasseId(utilisateurId, classeId)) {
            DroitPublicationEntity droit = new DroitPublicationEntity();
            droit.setUtilisateurId(utilisateurId);
            droit.setClasseId(classeId);
            droit.setPeutPublier(true);
            droit.setPeutModerer(false);
            droit.setDateAttribution(new Date());
            daoAccessorService.getRepository(DroitPublicationRepository.class).save(droit);
            log.info("Publication rights granted to professor {} for class {}", utilisateurId, classeId);
        }
    }

    private void creerRelationParentEleve(String parentId, String eleveId) {
        if (!daoAccessorService.getRepository(ParentEleveRepository.class)
                .existsByParentIdAndEleveId(parentId, eleveId)) {
            ParentEleveEntity relation = new ParentEleveEntity();
            relation.setParentId(parentId);
            relation.setEleveId(eleveId);
            daoAccessorService.getRepository(ParentEleveRepository.class).save(relation);
        }
    }
    public void rejeterDemandeAcces(String demandeId, String motifRejet) throws SchoolException {
        log.info("Rejet de la demande d'accès {}", demandeId);

        DemandeAccesEntity demande = daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findById(demandeId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Demande d'accès introuvable"));

        if (demande.getEtat() != EtatDemandeAcces.EN_ATTENTE) {
            throw new SchoolException(SchoolErrorCode.INVALID_STATE,
                    "Seules les demandes EN_ATTENTE peuvent être rejetées");
        }

        // Vérifier si l'utilisateur a déjà accès (uniquement pour les non-professeurs)
        boolean isProfesseur = PROFIL_PROFESSEUR.equals(profilDeDemande(demande));
        boolean hasAccess = false;
        // Demande d'un parent pour son enfant : c'est l'accès de l'enfant qui compte
        String beneficiaireId = demande.isEstParent() && demande.getEleveAssocieId() != null
                && !demande.getEleveAssocieId().isBlank()
                ? demande.getEleveAssocieId() : demande.getUtilisateur().getId();

        if (!isProfesseur) {
            hasAccess = daoAccessorService.getRepository(AccederRepository.class)
                    .existsByUtilisateurIdAndClasseId(beneficiaireId, demande.getClasse().getId());
        } else {
            // Pour les professeurs, vérifier s'ils ont des droits de publication
            hasAccess = daoAccessorService.getRepository(DroitPublicationRepository.class)
                    .existsByUtilisateurIdAndClasseId(demande.getUtilisateur().getId(), demande.getClasse().getId());
        }

        if (hasAccess) {
            throw new SchoolException(SchoolErrorCode.ALREADY_EXISTS,
                    "L'utilisateur a déjà accès à cette classe, vous ne pouvez pas rejeter la demande");
        }

        // Update request status
        demande.setEtat(EtatDemandeAcces.REJETEE);
        demande.setDateTraitement(new Date());
        demande.setMotifRejet(motifRejet);
        daoAccessorService.getRepository(DemandeAccesRepository.class).save(demande);

        // Send rejection email — compte créé par l'inscription avec code de classe : e-mail dédié (le compte
        // reste en attente, sans mot de passe ; une nouvelle inscription avec le même e-mail reste possible).
        if (inscriptionClasseService.estEnAttenteInscriptionClasse(demande.getUtilisateur())) {
            inscriptionClasseService.notifierRefus(demande.getUtilisateur(), demande.getClasse(), motifRejet);
        } else if (cmr.notep.business.services.InscriptionParentService.estDemandePourEnfant(demande)) {
            // Demande d'un parent pour son enfant : e-mail (avec le motif) + notification CHILD_ACCESS_REJECTED
            inscriptionParentService.notifierEnfantRefuse(demande, motifRejet);
            log.info("Demande d'accès (enfant) rejetée avec succès");
            return;
        } else {
            if (!demande.isEstParent()) {
                inscriptionClasseService.notifierRefusRoleEleveSiDemande(demande.getUtilisateur(), motifRejet);
            }
            // Après commit, sans mapper toute l'entité (Dozer chargerait les associations paresseuses)
            inscriptionClasseService.notifierAccesRefuse(demande.getUtilisateur(), demande.getClasse(), motifRejet);
        }

        // Send rejection notification to the student
        try {
            String moderatorName = demande.getClasse().getModerator() != null
                    ? demande.getClasse().getModerator().getPrenom() + " " + demande.getClasse().getModerator().getNom()
                    : "Modérateur";
            notificationService.createAccessRejectedNotification(
                    demande.getClasse().getId(),
                    demande.getClasse().getNom(),
                    demande.getUtilisateur().getId(),
                    moderatorName,
                    motifRejet
            );
        } catch (Exception e) {
            log.error("Erreur lors de la notification de rejet: {}", e.getMessage());
        }

        log.info("Demande d'accès rejetée avec succès");
    }

    private void mettreAJourStatutEleve(String eleveId, EtatUtilisateur etat) {
        UtilisateursEntity eleve = daoAccessorService.getRepository(UtilisateursRepository.class)
                .findById(eleveId)
                .orElseThrow(() -> new SchoolException(SchoolErrorCode.NOT_FOUND, "Élève non trouvé"));

        if (eleve.getEtat() != etat) {
            eleve.setEtat(etat);
            daoAccessorService.getRepository(UtilisateursRepository.class).save(eleve);
        }
    }

    private void finaliserDemande(DemandeAccesEntity demande) {
        demande.setEtat(EtatDemandeAcces.APPROUVEE);
        demande.setDateTraitement(new Date());
        daoAccessorService.getRepository(DemandeAccesRepository.class).save(demande);
    }
    public void retirerAcces(String utilisateurId, String classeId) throws SchoolException {
        log.info("Retirer l'accès de l'utilisateur {} à la classe {}", utilisateurId, classeId);

        // L'accès d'un professeur tient en deux lignes : acceder (membre) et droit_publication (publier /
        // modérer). L'une peut exister sans l'autre (droits attribués à la main, accès déjà retiré…) : on
        // retire ce qui existe, et l'erreur n'est levée que s'il ne reste vraiment rien.
        Optional<AccederEntity> acceder = daoAccessorService.getRepository(AccederRepository.class)
                .findByUtilisateurIdAndClasseId(utilisateurId, classeId);
        Optional<DroitPublicationEntity> droit = daoAccessorService.getRepository(DroitPublicationRepository.class)
                .findByUtilisateurIdAndClasseId(utilisateurId, classeId);
        boolean demandes = !daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findAllByUtilisateurIdAndClasseId(utilisateurId, classeId).isEmpty();
        if (acceder.isEmpty() && droit.isEmpty() && !demandes) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "L'utilisateur n'a pas accès à cette classe");
        }

        acceder.ifPresent(a -> daoAccessorService.getRepository(AccederRepository.class).delete(a));
        // Sans cela le professeur restait listé (et gardait le droit de publier) après « Retirer l'accès »
        droit.ifPresent(d -> daoAccessorService.getRepository(DroitPublicationRepository.class).delete(d));

        // Delete all access requests (any state) for this user+class
        daoAccessorService.getRepository(DemandeAccesRepository.class)
                .deleteAllByUtilisateurIdAndClasseId(utilisateurId, classeId);

        log.info("Accès et demandes d'accès retirés avec succès");
    }

//    public List<Utilisateurs> obtenirUtilisateursAvecAcces(String classeId) throws SchoolException {
//        log.info("Obtenir tous les utilisateurs ayant accès à la classe {}", classeId);
//
//        // Verify class exists
//        if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
//            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable");
//        }
//
//        // Récupérer les utilisateurs avec accès direct
//        List<Utilisateurs> utilisateursAcces = daoAccessorService.getRepository(AccederRepository.class)
//                .findByClasseId(classeId)
//                .stream()
//                .map(acceder -> dozerMapperBean.map(acceder.getUtilisateur(), Utilisateurs.class))
//                .collect(Collectors.toList());
//
//        // Récupérer les professeurs avec droits de publication
//        List<Utilisateurs> professeursAvecDroits = daoAccessorService.getRepository(DroitPublicationRepository.class)
//                .findByClasseId(classeId)
//                .stream()
//                .map(droit -> dozerMapperBean.map(droit.getUtilisateur(), Utilisateurs.class))
//                .collect(Collectors.toList());
//
//        // Fusionner les listes et supprimer les doublons
//        List<Utilisateurs> result = new ArrayList<>();
//        result.addAll(utilisateursAcces);
//        result.addAll(professeursAvecDroits);
//
//        return result.stream()
//                .distinct()
//                .collect(Collectors.toList());
//    }


    public List<Utilisateurs> obtenirUtilisateursAvecAcces(String classeId) throws SchoolException {
        log.info("Obtenir tous les utilisateurs ayant accès à la classe {}", classeId);

        // Verify class exists
        if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable");
        }

        return daoAccessorService.getRepository(AccederRepository.class)
                .findByClasseId(classeId)
                .stream()
                .map(acceder -> mapUtilisateursEntityToModele(acceder.getUtilisateur(), profilDansClasse(acceder)))
                .collect(Collectors.toList());
    }
    public List<Classes> obtenirClassesAccessibles(String utilisateurId) throws SchoolException {
        return obtenirClassesAccessibles(utilisateurId, null);
    }

    /**
     * Une session élève ou parent ne liste que les classes rejointes sous ce profil : les classes où le même
     * compte enseigne (profil PROFESSEUR, ou accès ancien d'un modérateur / créateur / titulaire de droits)
     * appartiennent à son profil professeur.
     */
    private boolean visiblePourProfil(AccederEntity acces, String profilSession) {
        if (!PROFIL_ELEVE.equals(profilSession) && !PROFIL_PARENT.equals(profilSession)) return true;
        String profil = normaliserProfil(acces.getProfil());
        if (profil != null) return profil.equals(profilSession);
        ClassesEntity classe = acces.getClasse();
        if (classe == null) return true;
        String id = acces.getUtilisateurId();
        boolean enseigne = (classe.getModerator() != null && id.equals(classe.getModerator().getId()))
                || id.equals(classe.getCreatorId())
                || daoAccessorService.getRepository(DroitPublicationRepository.class)
                        .existsByUtilisateurIdAndClasseId(id, classe.getId());
        return !enseigne;
    }

    public List<Classes> obtenirClassesAccessibles(String utilisateurId, String profilSession) throws SchoolException {
        log.info("Obtenir toutes les classes accessibles par l'utilisateur {} (profil de session {})", utilisateurId, profilSession);

        // Verify user exists
        if (!daoAccessorService.getRepository(UtilisateursRepository.class).existsById(utilisateurId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Utilisateur introuvable");
        }

        return daoAccessorService.getRepository(AccederRepository.class)
                .findByUtilisateurId(utilisateurId)
                .stream()
                .filter(acceder -> visiblePourProfil(acceder, profilSession))
                .map(acceder -> dozerMapperBean.map(acceder.getClasse(), Classes.class))
                .collect(Collectors.toList());
    }

    public List<Utilisateurs> obtenirUtilisateursAvecAcces(List<String> classeIds) throws SchoolException {
        log.info("Obtenir les utilisateurs ayant accès aux classes {}", classeIds);

        if (classeIds == null || classeIds.isEmpty()) {
            throw new SchoolException(SchoolErrorCode.INVALID_INPUT, "Au moins un ID de classe doit être fourni");
        }

        for (String classeId : classeIds) {
            if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
                throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable avec l'ID: " + classeId);
            }
        }

        List<AccederEntity> accesList = daoAccessorService.getRepository(AccederRepository.class)
                .findByClasseIdIn(classeIds);

        return accesList.stream()
                .map(acceder -> {
                    if (acceder.getUtilisateur() == null) {
                        log.warn("Utilisateur non trouvé pour l'accès: {}", acceder);
                        return null;
                    }
                    return mapUtilisateursEntityToModele(acceder.getUtilisateur(), profilDansClasse(acceder));
                })
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }


    private Utilisateurs mapUtilisateursEntityToModele(UtilisateursEntity entity, String type) {
        // Compte multi-profils : le sous-type chargé par Hibernate peut ne pas être celui du profil dans la
        // classe ; Dozer ne copie alors que les champs communs, ce qui suffit à ces listes.
        if ("PROFESSEUR".equals(type)) {
            return dozerMapperBean.map(entity, Professeurs.class);
        } else if ("ELEVE".equals(type)) {
            return dozerMapperBean.map(entity, Eleves.class);
        } else if ("REPETITEUR".equals(type)) {
            return dozerMapperBean.map(entity, Repetiteurs.class);
        } else if ("PARENT".equals(type)) {
            return dozerMapperBean.map(entity, Parents.class);
        } else {
            return dozerMapperBean.map(entity, Utilisateurs.class);
        }
    }
    public List<DemandeAccesDto> obtenirDemandesAccesPourClasse(String classeId) throws SchoolException {
        log.info("Obtenir toutes les demandes d'accès pour la classe {}", classeId);

        // Verify class exists
        if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable");
        }

        return daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findByClasseId(classeId)
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    /** All access requests made by (or for) this user, any state — used for the student's "my classes" view. */
    public List<DemandeAccesDto> obtenirDemandesAccesDeUtilisateur(String utilisateurId) throws SchoolException {
        log.info("Obtenir les demandes d'accès de l'utilisateur {}", utilisateurId);
        return daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findByUtilisateurId(utilisateurId)
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    private DemandeAccesDto convertToDto(DemandeAccesEntity entity) {
        UtilisateursEntity u = entity.getUtilisateur();
        // Demande faite au titre de parent : type PARENT, même si le compte a aussi un autre rôle.
        // Profil de la demande (profil actif du demandeur), pas le type global du compte : un compte gestionnaire +
        // élève + professeur qui demande en tant qu'élève est affiché « Élève ».
        String type = normaliserProfil(entity.getProfil());
        if (type == null) {
            type = entity.isEstParent() && userSubtypeService.isParent(u.getId())
                    ? "PARENT" : userSubtypeService.typeUtilisateur(u.getId());
        }
        if (type == null || "GESTIONNAIRE".equals(type)) type = "UTILISATEUR";
        // Demande d'un parent pour son enfant : enfant concerné (« pour l'enfant … » côté professeur)
        UtilisateursEntity enfant = entity.getEleveAssocieId() == null || entity.getEleveAssocieId().isBlank() ? null
                : daoAccessorService.getRepository(UtilisateursRepository.class).findById(entity.getEleveAssocieId()).orElse(null);

        return DemandeAccesDto.builder()
                .id(entity.getId())
                .utilisateurId(u.getId())
                .utilisateurNom(u.getNom())
                .utilisateurPrenom(u.getPrenom())
                .utilisateurEmail(u.getEmail())
                .utilisateurTelephone(u.getTelephone())
                .typeUtilisateur(type)
                .classeId(entity.getClasse().getId())
                .classeNom(entity.getClasse().getNom())
                .codeActivation(entity.getCodeActivation())
                .etat(entity.getEtat().name())
                .dateDemande(entity.getDateDemande())
                .dateTraitement(entity.getDateTraitement())
                .motifRejet(entity.getMotifRejet())
                .eleveAssocieId(enfant != null ? enfant.getId() : null)
                .eleveAssocieNom(enfant != null ? enfant.getNom() : null)
                .eleveAssociePrenom(enfant != null ? enfant.getPrenom() : null)
                .build();
    }

    public List<DemandeAccesDto> obtenirDemandesAccesEnAttentePourClasse(String classeId) throws SchoolException {
        log.info("Obtenir les demandes d'accès en attente pour la classe {}", classeId);

        // Verify class exists
        if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable");
        }

        return daoAccessorService.getRepository(DemandeAccesRepository.class)
                .findByClasseIdAndEtat(classeId, EtatDemandeAcces.EN_ATTENTE)
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    public List<UtilisateurSimpleDto> obtenirUtilisateursAvecAccesSimple(String classeId) throws SchoolException {
        return obtenirUtilisateursAvecAccesSimple(classeId, false);
    }

    /** @param details true pour un gestionnaire de la classe : ajoute état, coordonnées, date de création… */
    public List<UtilisateurSimpleDto> obtenirUtilisateursAvecAccesSimple(String classeId, boolean details) throws SchoolException {
        log.info("Obtenir tous les utilisateurs ayant accès à la classe {} (simple)", classeId);

        if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
            throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable");
        }

        return daoAccessorService.getRepository(AccederRepository.class)
                .findByClasseId(classeId)
                .stream()
                .map(acceder -> mapToUtilisateurSimpleDto(acceder, details))
                .collect(Collectors.toList());
    }

    public List<UtilisateurSimpleDto> obtenirUtilisateursAvecAccesSimple(List<String> classeIds) throws SchoolException {
        return obtenirUtilisateursAvecAccesSimple(classeIds, false);
    }

    public List<UtilisateurSimpleDto> obtenirUtilisateursAvecAccesSimple(List<String> classeIds, boolean details) throws SchoolException {
        log.info("Obtenir les utilisateurs ayant accès aux classes {} (simple)", classeIds);

        if (classeIds == null || classeIds.isEmpty()) {
            throw new SchoolException(SchoolErrorCode.INVALID_INPUT, "Au moins un ID de classe doit être fourni");
        }

        for (String classeId : classeIds) {
            if (!daoAccessorService.getRepository(ClassesRepository.class).existsById(classeId)) {
                throw new SchoolException(SchoolErrorCode.NOT_FOUND, "Classe introuvable avec l'ID: " + classeId);
            }
        }

        List<AccederEntity> accesList = daoAccessorService.getRepository(AccederRepository.class)
                .findByClasseIdIn(classeIds);

        return accesList.stream()
                .map(acceder -> {
                    if (acceder.getUtilisateur() == null) {
                        log.warn("Utilisateur non trouvé pour l'accès: {}", acceder);
                        return null;
                    }
                    return mapToUtilisateurSimpleDto(acceder, details);
                })
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }

    private UtilisateurSimpleDto mapToUtilisateurSimpleDto(AccederEntity acces, boolean details) {
        UtilisateursEntity entity = acces.getUtilisateur();
        UtilisateurSimpleDto dto = new UtilisateurSimpleDto();
        dto.setId(entity.getId());
        dto.setNom(entity.getNom());
        dto.setPrenom(entity.getPrenom());
        dto.setEmail(entity.getEmail());
        // Rôle DANS la classe (profil de l'accès), pas le type global du compte
        dto.setTypeUtilisateur(profilDansClasse(acces));
        // Droits effectifs dans la classe (lisibles par tous les membres : ils conditionnent ce que chacun voit)
        DroitPublicationEntity droit = daoAccessorService.getRepository(DroitPublicationRepository.class)
                .findByUtilisateurIdAndClasseId(entity.getId(), acces.getClasseId()).orElse(null);
        // Le modérateur principal et le créateur de la classe publient et modèrent d'office
        ClassesEntity classeMembre = acces.getClasse();
        boolean responsable = classeMembre != null
                && ((classeMembre.getModerator() != null && entity.getId().equals(classeMembre.getModerator().getId()))
                        || entity.getId().equals(classeMembre.getCreatorId()))
                && PROFIL_PROFESSEUR.equals(profilDansClasse(acces));
        dto.setPeutPublier(responsable || (droit != null && (droit.isPeutPublier() || droit.isPeutModerer())));
        dto.setPeutModerer(responsable || (droit != null && droit.isPeutModerer()));
        if (details) {
            dto.setEtat(entity.getEtat() != null ? entity.getEtat().name() : null);
            dto.setTelephone(entity.getTelephone());
            dto.setAdresse(entity.getAdresse());
            dto.setCreationDate(entity.getCreationDate());
            // Colonnes propres au sous-type, seulement si l'entité est déjà chargée sous ce sous-type
            Object real = org.hibernate.Hibernate.unproxy(entity);
            if (real instanceof ElevesEntity eleve) {
                dto.setNiveau(eleve.getNiveau());
            } else if (real instanceof ProfesseursEntity prof) {
                dto.setMatriculeProfesseur(prof.getMatriculeProfesseur());
            }
        }
        return dto;
    }
}




