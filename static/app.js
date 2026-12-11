(()=>{
  "use strict";

  const ui = document.querySelector("#view");
  const modal = document.querySelector("#dialog");
  const form = document.querySelector("#dialog-form");
  const submit = document.querySelector("#submit");
  const formError = document.querySelector("#form-error");
  const notice = document.querySelector("#notice");
  const loginPanel = document.querySelector("#login");
  const loginForm = document.querySelector("#login-form");
  const loginError = document.querySelector("#login-error");
  const navigation = document.querySelector("nav");
  const session = document.querySelector("#session");
  const number = new Intl.NumberFormat("fr-TN", {maximumFractionDigits: 2});
  const labels = {
    planifiee:"Planifiée", urgente:"Urgente", en_cours:"En cours", terminee:"Terminée",
    annulee:"Annulée", refusee:"Refusée", en_attente:"En attente", a_faire:"À faire",
    nouvelle:"Nouvelle", traitee:"Traitée", rejetee:"Rejetée", pluie:"Pluie",
    ravageurs:"Ravageurs", maturite_optimale:"Maturité optimale", autre:"Autre",
    disponible:"Disponible", indisponible:"Indisponible", en_panne:"En panne",
    affectee:"Affectée", en_route:"En route", retardee:"Retardée", livree:"Livrée",
    ouvrier:"Ouvrier", tracteur:"Tracteur", benne:"Benne", materiel:"Matériel",
    panne:"Panne", retard:"Retard", benne_endommagee:"Benne endommagée",
    origine_a_verifier:"Origine à vérifier", ecart_a_traiter:"Écart à traiter",
    poids_conforme:"Poids conforme", ecart_accepte:"Écart accepté", ecart_refuse:"Écart refusé",
    actif:"Actif", desactive:"Désactivé"
  };
  const profils = {
    agriculteur:"Agriculteur", chef_equipe:"Chef d’équipe",
    transporteur:"Transporteur", administrateur:"Administrateur"
  };
  const statutCompte = compte => ["true","1"].includes(compte.desactive?.trim()) ? "desactive" : "actif";
  const demands = ["planifiee", "urgente"];
  const accesPersonnel = {
    agriculteur: ["recoltes","Mes récoltes"],
    chef_equipe: ["tournees","Mes tournées"],
    transporteur: ["logistique","Mes livraisons"],
  };
  let data;
  let activeForm;
  let noticeTimer;

  const h = (text = "") => String(text).replace(/[&<>"']/g, char => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"})[char]);
  const get = (set, key) => data[set].find(row => row.id === key);
  const name = (set, key) => get(set, key)?.nom ?? get(set, key)?.libelle ?? key ?? "—";
  const date = value => value ? value.slice(0, 10).split("-").reverse().join("/") : "—";
  const when = value => value ? `${date(value)} à ${value.slice(11, 16)}` : "—";
  const amount = value => number.format(Number(value || 0));
  const kg = value => `${amount(value)} kg`;
  const badge = value => `<span class="badge ${h(value)}">${h(labels[value] ?? value)}</span>`;
  const activate = (action, label, id = "", detail = "") =>
    `<button type="button" class="btn ${action.endsWith("-new") ? "primary" : "slim"}" data-action="${action}" data-id="${h(id)}" data-detail="${h(detail)}">${h(label)}</button>`;
  const link = (target, label) => `<a class="btn quiet slim" href="${target}">${label}</a>`;
  const heading = (title, description, actions = "") =>
    `<div class="heading"><div><h1>${title}</h1><p>${description}</p></div><div class="actions">${actions}</div></div>`;
  const panel = (title, contents, action = "") =>
    `<section class="panel"><div class="panel-head"><h2>${title}</h2>${action}</div>${contents}</section>`;
  const row = (title, subtitle, actions) =>
    `<div class="row"><div class="row-main"><strong>${title}</strong><small>${subtitle}</small></div><div class="row-end">${actions}</div></div>`;
  const empty = (message = "Aucun enregistrement.") => `<p class="empty">${message}</p>`;
  const table = (columns, rows) => rows.length
    ? `<div class="table-wrap"><table><thead><tr>${columns.map(c => `<th scope="col">${c}</th>`).join("")}</tr></thead><tbody>${rows.map(r => `<tr>${r.map(c => `<td>${c}</td>`).join("")}</tr>`).join("")}</tbody></table></div>`
    : empty();

  const latest = (list, key, id) => list.filter(r => r[key] === id).sort((a, b) =>
    (b.horodatage ?? b.date).localeCompare(a.horodatage ?? a.date))[0];
  const awaiting = () => data.recoltes.filter(r => demands.includes(r.statut) &&
    !data.tournees.some(t => t.statut !== "annulee" && t.etape.some(e => e.recolteRef === r.id)));
  const openAlerts = () => data.alertes.filter(a => ["nouvelle", "en_cours"].includes(a.statut));
  const bins = () => data.ressources.filter(r => r.tag === "benne");
  const accounts = role => data.comptes.filter(r => r.profil === role);
  const administration = () => data.utilisateur.profil === "administrateur";
  const availableShipments = () => data.livraisons.filter(l => l.statut === "livree" &&
    !data.receptions.some(r => r.livraisonRef === l.id));

  function dashboard() {
    const net = data.receptions.reduce((total, r) => total + Number(r.pesee?.poidsNetKg ?? 0), 0);
    const district = data.vergers.map(v => {
      const ids = data.recoltes.filter(r => r.vergerRef === v.id).map(r => r.id);
      const weight = data.tournees.flatMap(t => t.etape)
        .filter(e => ids.includes(e.recolteRef)).reduce((sum, e) => sum + Number(e.quantiteRecolteeKg), 0);
      return [v.nom, weight];
    });
    const max = Math.max(1, ...district.map(([, v]) => v));
    const metrics = [
      ["⌾", "Vergers suivis", data.vergers.length, "Registre de la coopérative"],
      ["◒", "Récoltes à planifier", awaiting().length, "Demandes sans tournée"],
      ["◇", "Alertes ouvertes", openAlerts().length, "À traiter sur le terrain"],
      ["◉", "Poids net réceptionné", kg(net), "Pesées au pressoir"],
    ];
    const bars = district.map(([title, value]) =>
      `<div class="bar-line"><label><strong>${h(title)}</strong><span>${kg(value)}</span></label><div class="bar"><span style="width:${value / max * 100}%"></span></div></div>`).join("");
    const recent = [...data.recoltes].sort((a, b) => b.dateDeclaration.localeCompare(a.dateDeclaration)).slice(0, 4);
    const annee = (recent[0]?.dateSouhaitee ?? data.aujourdhui).slice(0, 4);
    return `<section class="hero"><div><span class="season">Campagne ${h(annee)} · Sfax</span><h1>Pilotage de la collecte</h1>
      <p>Des vergers au pressoir, suivez les récoltes de la coopérative.</p>
      ${activate("recolte-new","＋ Déclarer une récolte")}</div></section>
      <div class="metrics">${metrics.map(([icon, label, value, detail]) => `<div class="metric">
        <span class="icon" aria-hidden="true">${icon}</span><div class="metric-label">${label}</div><strong>${value}</strong><small>${detail}</small></div>`).join("")}</div>
      ${workQueue()}
      <div class="dashboard-grid">${panel("Récoltes récentes", recent.length
        ? recent.map(r => row(h(name("vergers",r.vergerRef)), `${date(r.dateSouhaitee)} · ${kg(r.quantiteEstimeeKg)} estimés`, badge(r.statut))).join("")
        : empty(), link("#recoltes", "Toutes les récoltes"))}
      ${panel("Collecte par verger", `<p class="muted">Quantités déclarées sur le terrain</p>${bars ? `<div class="bars">${bars}</div>` : empty()}`)}</div>`;
  }

  function workQueue() {
    const ecarts = data.receptionsLots.filter(ligne =>
      statutReception(ligne,get("receptions",ligne.id)) === "ecart_a_traiter");
    const urgences = awaiting().filter(r => r.type === "urgente")
      .sort((a,b) => a.dateSouhaitee.localeCompare(b.dateSouhaitee));
    const entries = [
      ...ecarts.map(ligne => row(
        `Écart de réception · ${h(ligne.id)}`,
        `${h(ligne.lotRef)} · ${kgLot(ligne.poidsAnnonceKg)} annoncés · ${kgLot(ligne.poidsNetKg)} pesés`,
        activate("ecart-edit","Traiter l’écart",ligne.id))),
      ...urgences.map(r => row(
        `Récolte urgente · ${h(name("vergers",r.vergerRef))}`,
        `${h(r.id)} · ${date(r.dateSouhaitee)} · ${kg(r.quantiteEstimeeKg)} estimés`,
        activate("tournee-new","Planifier la tournée",r.id))),
      ...openAlerts().map(a => row(
        `Alerte · ${h(labels[a.type] ?? a.type)}`,
        `${h(name("vergers",a.vergerRef))} · ${when(a.horodatage)} · ${h(labels[a.statut])}`,
        activate("alerte-treat","Traiter l’alerte",a.id))),
    ];
    return panel("À traiter",entries.join("") || empty("Aucune action prioritaire en attente."));
  }

  function vergers() {
    return heading("Vergers", "Parcelles, localisation et maturité des olives.", activate("verger-new", "＋ Ajouter un verger")) +
      `<div class="cards">${data.vergers.map(v => {
        const maturity = latest(data.maturite,"vergerRef",v.id);
        const coordinates = v.position;
        const location = `https://www.openstreetmap.org/?mlat=${encodeURIComponent(coordinates.latitude)}&mlon=${encodeURIComponent(coordinates.longitude)}#map=14/${encodeURIComponent(coordinates.latitude)}/${encodeURIComponent(coordinates.longitude)}`;
        return `<section class="panel card"><h2>${h(v.nom)}</h2><p class="muted">${h(v.localite)} · ${h(name("comptes",v.agriculteurRef))}</p>
          <h3 class="subsection">Parcelles</h3>${v.parcelle.map(p => row(h(p.nom),h(name("varietes",p.varieteRef)),`${amount(p.superficieHa)} ha`)).join("")}
          <p class="muted">Maturité ${maturity ? `${amount(maturity.maturitePct)} % · ${when(maturity.horodatage)}` : "non mesurée"}</p>
          ${maturity?.methodeObservation ? `<p><small>${h(maturity.methodeObservation)}</small></p>` : ""}
          <div class="card-actions"><a class="btn quiet slim" href="${location}" target="_blank" rel="noopener">Ouvrir sur la carte</a></div></section>`;
      }).join("") || empty()}</div>`;
  }

  function recoltes() {
    return heading(administration() ? "Récoltes" : "Mes récoltes", "Déclarez les demandes et suivez leur statut.", activate("recolte-new", "＋ Déclarer une récolte")) +
      panel("Demandes de récolte",table(["Verger","Type","Date souhaitée","Poids estimé","Statut","Actions"],
        [...data.recoltes].reverse().map(r => [
          `${h(name("vergers", r.vergerRef))}<br><small>${h(r.id)}${data.alertes.filter(a => a.recolteRef === r.id).map(a => ` · Alerte ${h(a.id)}`).join("")}</small>`,
          h(labels[r.type]), date(r.dateSouhaitee),
          kg(r.quantiteEstimeeKg), `${badge(r.statut)}${r.motifRefus ? `<br><small>${h(r.motifRefus)}</small>` : ""}`,
          demands.includes(r.statut) ? `<div class="actions">${activate("recolte-edit","Gérer",r.id)}</div>` : "—"])));
  }

  function tournees() {
    const intro = administration()
      ? heading("Tournées","Planifiez les collectes et suivez les quantités sur le terrain.",activate("tournee-new","＋ Planifier une tournée"))
      : heading("Mes tournées","Consultez vos étapes et renseignez l’avancement sur le terrain.");
    return intro +
      `<div class="cards">${[...data.tournees].reverse().map(t => `<section class="panel card">
        <div class="panel-head"><h2>${date(t.date)}</h2>${badge(t.statut)}</div><p class="muted">${h(name("comptes",t.chefEquipeRef))} · ${h(t.id)}</p>
        <h3 class="subsection">Étapes</h3>${t.etape.map(e => {
          const harvest = get("recoltes",e.recolteRef);
          const canUpdate = ["planifiee","en_cours","en_attente"].includes(t.statut) && e.statut !== "terminee";
          return row(h(name("vergers",harvest?.vergerRef)),`${amount(e.avancementPct)} % · ${kg(e.quantiteRecolteeKg)}`,
            canUpdate ? activate("tournee-progress","Avancement",t.id,e.recolteRef) : badge(e.statut));
        }).join("")}<p class="muted">${(t.affectation ?? []).map(a => h(name("ressources",a.ressourceRef))).join(" · ") || "Ressources à définir"}</p>
        ${administration() && ["planifiee","en_attente"].includes(t.statut) ? `<div class="card-actions">${activate("tournee-cancel","Annuler la tournée",t.id)}</div>` : ""}</section>`).join("") || empty("Aucune tournée attribuée.")}</div>`;
  }

  function alertes() {
    return heading("Alertes terrain", "Signalez un problème ou une maturité optimale.", activate("alerte-new","＋ Signaler une alerte")) +
      `<div class="cards">${[...data.alertes].reverse().map(a => `<section class="panel card"><div class="panel-head"><h2>${h(labels[a.type])}</h2>${badge(a.statut)}</div>
        <p class="muted">${h(name("vergers",a.vergerRef))} · ${when(a.horodatage)}</p><p class="subsection">${h(a.description)}</p>
        ${a.decision ? `<p><strong>Décision</strong> ${h(a.decision)}</p>` : ""}
        ${a.recolteRef ? `<p><a href="#recoltes">Récolte ${h(a.recolteRef)}</a></p>` : ""}
        ${["nouvelle","en_cours"].includes(a.statut) ? `<div class="card-actions">${activate("alerte-treat","Traiter l’alerte",a.id)}</div>` : ""}</section>`).join("") || empty()}</div>`;
  }

  function logistique() {
    const intro = administration() ? heading("Logistique", "Consultez le matériel, les disponibilités et les livraisons.") +
      `<div class="dashboard-grid">${panel("Parc de ressources",table(["Ressource","Type","État"],data.ressources.map(r => [
        h(r.libelle), `${h(labels[r.tag])}${r.capaciteKg ? ` · ${kg(r.capaciteKg)}` : ""}`, badge(r.statut)])))}
      ${panel("Calendrier", table(["Date","Ressource","État"],[...data.calendrier].sort((a,b)=>b.date.localeCompare(a.date)).map(r =>
        [date(r.date),h(name("ressources",r.ressourceRef)),badge(r.statut)])), activate("calendrier-new","Saisir une disponibilité"))}</div>`
      : heading("Mes livraisons","Consultez les livraisons qui vous sont affectées et mettez à jour leur statut.");
    return intro + panel("Livraisons", table(["Benne","Pressoir","Transporteur","Arrivée prévue","Statut","Actions"],
        [...data.livraisons].reverse().map(l => [`${h(name("ressources",l.benneRef))}<br><small>${h(l.id)}</small>`,h(name("pressoirs",l.pressoirRef)),
          h(name("comptes",l.transporteurRef)),when(l.heureArriveePrevue),badge(l.statut),
          ["affectee","en_route","retardee"].includes(l.statut) ? `<div class="actions">${activate("livraison-progress","Mettre à jour",l.id)}
          ${["en_route","retardee"].includes(l.statut) ? activate("incident-new","Signaler un incident",l.id) : ""}</div>` : "—"])),
        administration() ? activate("livraison-new","＋ Affecter une livraison") : "") +
      panel("Incidents de livraison",table(["Type","Livraison","Heure","Description"], (data.incidents ?? []).map(i => [
        h(labels[i.type]),h(i.livraisonRef),when(i.horodatage),h(i.description)])));
  }

  function pressoir() {
    const received = [...data.receptions].sort((a,b)=>b.heureArrivee.localeCompare(a.heureArrivee));
    return heading("Pressoir", "Enregistrez les arrivées et les pesées.", activate("reception-new","＋ Réceptionner une benne")) +
      panel("Réceptions", table(["Benne","Pressoir","Arrivée","Poids net","Qualité","Actions"],received.map(r => {
        const l = get("livraisons",r.livraisonRef);
        return [`${h(name("ressources",r.benneRef ?? l?.benneRef))}${r.motif ? `<br><small>${h(r.motif)}</small>` : ""}`,
          h(name("pressoirs",r.pressoirRef ?? l?.pressoirRef)), when(r.heureArrivee), r.pesee ? kg(r.pesee.poidsNetKg) : "En attente",
          h(r.pesee?.qualite ?? "—"), r.pesee ? "—" :
          activate("pesee-record","Saisir la pesée",r.id)];
      }))) + panel("Capacités publiées",table(["Pressoir","Date","Capacité","Poids net reçu","Reste disponible"],data.capacites.map(c => {
        const weight = poidsRecu(c.pressoirRef,c.date);
        return [h(name("pressoirs",c.pressoirRef)),date(c.date),kg(c.capaciteKg),kg(weight),kg(capaciteRestante(c,weight))];
      })));
  }

  const formatPoidsLot = new Intl.NumberFormat("fr-TN", {maximumFractionDigits: 8});
  const kgLot = value => `${formatPoidsLot.format(value)} kg`;
  const lotsDisponibles = () => data.lots.filter(l => Number(data.poidsLotDisponible[l.id]) > 0);
  const receptionsUtilisables = () => data.receptionsLots.filter(r => Number(r.poidsDisponibleKg) > 0);
  const origineLot = lot => data.vergers.find(v => v.parcelle.some(p => p.id === lot?.parcelleRef));
  const lotRoute = id => `#lots?lot=${encodeURIComponent(id)}`;
  const lotLink = id => link(lotRoute(id),h(id));
  const poidsOuVide = value => value == null ? "—" : kgLot(value);

  function statutReception(ligne, reception) {
    if (!ligne.lotRef) return "origine_a_verifier";
    if (ligne.poidsNetKg === null) return "en_attente";
    if (Number(ligne.ecartKg) === 0) return "poids_conforme";
    if (!reception.controleEcart) return "ecart_a_traiter";
    return reception.controleEcart.decision === "accepte" ? "ecart_accepte" : "ecart_refuse";
  }

  function ficheLot(id) {
    const retour = link("#lots","Retour aux lots");
    const lot = get("lots",id);
    if (!lot) return heading("Lot introuvable","Ce lot ne figure pas dans les données disponibles.",retour);

    const verger = origineLot(lot);
    const parcelle = verger?.parcelle.find(p => p.id === lot.parcelleRef);
    const tournee = get("tournees",lot.tourneeRef);
    const recolte = get("recoltes",lot.recolteRef);
    const livraisons = data.livraisons.filter(l => l.chargementLot?.lotRef === id);
    const receptions = data.receptionsLots.filter(r => r.lotRef === id);
    const receptionIds = new Set(receptions.map(r => r.id));
    const utilisations = data.triturations.flatMap(t => t.apport.filter(a => receptionIds.has(a.receptionRef))
      .map(a => [h(t.id),h(a.receptionRef),when(t.horodatage),kgLot(a.poidsKg)]));

    return heading(`Fiche du lot ${h(id)}`,h(verger?.nom ?? lot.parcelleRef),retour) +
      panel("Origine et récolte",[
        row("Parcelle",`${h(parcelle?.nom ?? lot.parcelleRef)} · ${h(name("varietes",lot.varieteRef))}`,
          h(name("comptes",lot.agriculteurRef))),
        row("Récolte et tournée",`${h(lot.recolteRef)} · ${h(lot.tourneeRef)} · ${date(tournee?.date ?? recolte?.dateSouhaitee)}`,
          `<strong>${kgLot(lot.poidsRecolteKg)} récoltés</strong>`),
      ].join("")) +
      panel("Transport",table(["Livraison","Benne","Huilerie","Arrivée prévue","Statut"],livraisons.map(l => [
        h(l.id),h(name("ressources",l.benneRef)),h(name("pressoirs",l.pressoirRef)),when(l.heureArriveePrevue),badge(l.statut),
      ]))) +
      panel("Réceptions et pesées",receptions.map(ligne => {
        const reception = get("receptions",ligne.id);
        const controle = reception.controleEcart;
        const statut = statutReception(ligne,reception);
        return `<section class="lot-reception"><h3>Réception ${h(ligne.id)}</h3>
          <p class="muted">${h(name("pressoirs",ligne.pressoirRef))} · ${when(reception.heureArrivee)}
            ${reception.livraisonRef ? " · " + h(reception.livraisonRef) : ""}</p>
          ${row("Poids annoncé",poidsOuVide(ligne.poidsAnnonceKg),"")}
          ${row("Poids net pesé",poidsOuVide(ligne.poidsNetKg),reception.pesee ? `Qualité ${h(reception.pesee.qualite)}` : "")}
          ${row("Écart",poidsOuVide(ligne.ecartKg),badge(statut))}
          ${row("Poids retenu pour la trituration",ligne.utilisable ? kgLot(ligne.poidsNetKg) : "—","")}
          ${controle ? row("Motif de la décision",h(controle.motif),when(controle.horodatage)) : ""}
          ${statut === "ecart_a_traiter" ? activate("ecart-edit","Traiter l’écart",ligne.id) : ""}</section>`;
      }).join("") || empty("Ce lot n’a pas encore de réception.")) +
      panel("Trituration",utilisations.length
        ? table(["Lot d’huile","Réception","Date","Poids utilisé"],utilisations)
        : empty("Aucune quantité de ce lot n’a encore été utilisée."));
  }

  function lots() {
    const etapes = data.tournees.flatMap(t => t.etape.filter(e => e.statut === "terminee")
      .map(e => {
        const deja = data.lots.filter(l => l.tourneeRef === t.id && l.recolteRef === e.recolteRef)
          .reduce((total,l) => total + Number(l.poidsRecolteKg), 0);
        const verger = get("recoltes", e.recolteRef)?.vergerRef;
        return [h(name("vergers",verger)), date(t.date), kgLot(e.quantiteRecolteeKg), kgLot(deja),
          Number(e.quantiteRecolteeKg) > deja ? activate("lot-new","Créer un lot",t.id,e.recolteRef) : "—"];
      }));
    const aRattacher = data.livraisons.filter(l => !l.chargementLot
      && lotsDisponibles().some(lot => lot.tourneeRef === l.tourneeRef));
    const arrivees = data.receptionsLots.map(ligne => {
      const reception = get("receptions", ligne.id);
      const statut = statutReception(ligne, reception);
      const livraison = get("livraisons", reception.livraisonRef);
      let action = "—";
      if (statut === "ecart_a_traiter") {
        action = activate("ecart-edit","Traiter l’écart",ligne.id);
      } else if (!ligne.lotRef && reception.tag === "receptionHorsPlanning" && lotsDisponibles().length) {
        action = activate("origine-edit","Rattacher l’origine",reception.id);
      } else if (!ligne.lotRef && livraison && aRattacher.includes(livraison)) {
        action = activate("chargement-edit","Rattacher le lot",livraison.id);
      } else if (statut === "en_attente") {
        action = link("#pressoir", "Saisir la pesée");
      }
      const ecart = ligne.ecartKg;
      return [h(ligne.id), ligne.lotRef ? lotLink(ligne.lotRef) : "—", h(name("pressoirs", ligne.pressoirRef)),
        ligne.poidsAnnonceKg === null ? "—" : kgLot(ligne.poidsAnnonceKg),
        ligne.poidsNetKg === null ? "—" : kgLot(ligne.poidsNetKg),
        ecart === null ? "—" : `${Number(ecart) > 0 ? "+" : ""}${kgLot(ecart)}`,
        `${badge(statut)}${reception.controleEcart ? `<br><small>${h(reception.controleEcart.motif)}</small>` : ""}`, action];
    });

    return heading("Lots et traçabilité", "Suivez l’origine des olives, de la parcelle à la trituration.") +
      panel("Réceptions et écarts de poids", table(
        ["Réception","Lot","Huilerie","Annoncé","Pesé net","Écart","Contrôle","Action"], arrivees)) +
      panel("Lots d’olives", `<label for="lot-search">Rechercher par lot ou parcelle</label>
        <input id="lot-search" class="lot-search" type="search" aria-controls="lot-results" placeholder="Ex. LOT-01 ou Puits Nord">
        <div id="lot-results">${table(["Lot","Parcelle","Récolté","Reste à affecter"], data.lots.map(l => {
        const verger = origineLot(l);
        const parcelle = verger?.parcelle.find(p => p.id === l.parcelleRef);
        return [lotLink(l.id), `${h(parcelle?.nom ?? l.parcelleRef)} · ${h(verger?.nom ?? "—")}`,
          kgLot(l.poidsRecolteKg), kgLot(data.poidsLotDisponible[l.id])];
      }))}</div><p id="no-lot-results" class="empty" role="status"></p>`) +
      panel("Livraisons à rattacher", table(["Livraison","Benne","Tournée","Action"], aRattacher.map(l =>
        [h(l.id), h(name("ressources", l.benneRef)), h(l.tourneeRef), activate("chargement-edit","Rattacher le lot", l.id)]))) +
      panel("Trituration", table(["Lot d’huile","Huilerie","Origines","Olives utilisées","Huile obtenue"],
        [...data.triturations].reverse().map(t => [h(t.id), h(name("pressoirs",t.pressoirRef)),
          t.apport.map(a => {
            const ligne = data.receptionsLots.find(r => r.id === a.receptionRef);
            const lot = get("lots", ligne?.lotRef);
            return `${h(lot?.id ?? a.receptionRef)} · ${h(origineLot(lot)?.nom ?? "—")} · ${kgLot(a.poidsKg)}`;
          }).join("<br>"),
          kgLot(t.apport.reduce((total,a) => total + Number(a.poidsKg),0)), kgLot(t.huileKg)])),
        receptionsUtilisables().length ? activate("trituration-new","Enregistrer une trituration") : "") +
      panel("Étapes récoltées", table(["Verger","Date","Récolté","Affecté aux lots","Action"], etapes));
  }

  function comptes() {
    const lignes = [["admin", "Administration", profils.administrateur, badge("actif"), "Compte intégré protégé"]];
    for (const compte of data.comptes) {
      if (compte.id.toLowerCase() === "admin") continue;
      lignes.push([
        h(compte.id), h(compte.nom), h(profils[compte.profil] ?? compte.profil),
        profils[compte.profil] ? badge(statutCompte(compte)) : "Profil sans accès",
        `<div class="actions">${activate("compte-edit","Modifier",compte.id)}
          ${activate("compte-password","Définir le mot de passe",compte.id)}</div>`
      ]);
    }
    return heading("Comptes et accès", "Gérez les profils et la connexion à OliveConnect.",
      link("/api/comptes/export","Exporter en XML") + activate("compte-new","Créer un compte")) + panel("Comptes utilisateurs",
      table(["Identifiant","Nom","Profil","Accès","Actions"], lignes));
  }

  const pages = {accueil:dashboard, vergers, recoltes, tournees, alertes, logistique, pressoir, lots, comptes};

  function render(scroll = false) {
    if (!data) return;
    const [target, search] = location.hash.slice(1).split("?",2);
    const personnel = accesPersonnel[data.utilisateur.profil];
    const page = personnel ? personnel[0] : Object.hasOwn(pages, target) ? target : "accueil";
    const lotId = page === "lots" ? new URLSearchParams(search).get("lot") : null;
    for (const item of navigation.querySelectorAll("a")) {
      item.hidden = Boolean(personnel && item.hash !== "#" + page);
      if (item.hash === `#${page}`) item.setAttribute("aria-current","page");
      else item.removeAttribute("aria-current");
      const label = item.querySelector("[data-nav-label]");
      if (label) label.textContent = personnel && item.hash === "#" + page ? personnel[1]
        : {"#recoltes":"Récoltes","#tournees":"Tournées","#logistique":"Logistique"}[item.hash];
    }
    if (data) {
      ui.innerHTML = lotId === null ? pages[page]() : ficheLot(lotId);
      ui.setAttribute("aria-busy","false");
    }
    if (scroll) {
      window.scrollTo(0,0);
      if (lotId !== null && data) {
        const title = ui.querySelector("h1");
        title.tabIndex = -1;
        title.focus({preventScroll:true});
      }
    }
  }

  const opts = (records, label) => records.map(r => [r.id, label(r)]);
  const statuses = list => list.map(x => [x,labels[x]]);
  const harvestOptions = () => opts(awaiting().sort((a,b) =>
    Number(b.type === "urgente") - Number(a.type === "urgente") || a.dateSouhaitee.localeCompare(b.dateSouhaitee)),
  r => `${labels[r.type]} · ${name("vergers",r.vergerRef)} · ${date(r.dateSouhaitee)} · ${kg(r.quantiteEstimeeKg)}`);
  const orchards = () => opts(data.vergers, r => r.nom);
  const mills = () => opts(data.pressoirs, r => r.nom);
  const resourceOptions = () => opts(data.ressources, r => r.libelle);
  const binsOptions = () => opts(bins(),r => r.libelle);
  const sel = (name, label, options, value = "", show) => ({kind:"select",name,label,options,value,show});
  const fld = (name, label, kind = "text", value = "", required = true, show) => ({name,label,kind,value,required,show});
  const checks = (name,label,options,value = "") => ({name,label,options,value,kind:"checks"});
  const hidden = (name,value) => ({name,value,kind:"hidden"});
  const whenField = (controller, value) => [controller,value];

  function formConfig(action, id, detail) {
    switch (action) {
      case "compte-new":
        return ["Créer un compte","compte",[
          hidden("operation","creer"),fld("id","Identifiant"),fld("nom","Nom"),
          sel("profil","Profil",Object.entries(profils)),fld("motDePasse","Mot de passe (12 caractères minimum)","password")
        ],"Créer le compte"];
      case "compte-edit": {
        const compte = get("comptes",id);
        const estSonCompte = id === data.utilisateur.id;
        return [`Modifier le compte ${id}`,"compte",[
          hidden("operation","modifier"),hidden("id",id),fld("nom","Nom","text",compte.nom),
          estSonCompte ? hidden("profil",compte.profil) : sel("profil","Profil",Object.entries(profils),compte.profil),
          estSonCompte ? hidden("statut","actif") : sel("statut","Accès",statuses(["actif","desactive"]),statutCompte(compte))
        ]];
      }
      case "compte-password":
        return [`Définir le mot de passe de ${id}`,"compte",[
          hidden("operation","mot-de-passe"),hidden("id",id),
          fld("motDePasse","Nouveau mot de passe (12 caractères minimum)","password")
        ]];
      case "verger-new":
        return ["Ajouter un verger","verger",[
          fld("nom","Nom du verger"),fld("localite","Localité"),sel("agriculteur","Agriculteur",opts(accounts("agriculteur"),c=>c.nom)),
          fld("latitude","Latitude","decimal"),fld("longitude","Longitude","decimal"),
          fld("parcelle","Nom de la parcelle"),sel("variete","Variété",opts(data.varietes,v=>v.nom)),
          fld("superficie","Superficie (ha)","decimal")]];
      case "recolte-new":
        return ["Déclarer une récolte","recolte",[sel("verger","Verger",orchards()),sel("type","Type",statuses(demands),"planifiee"),
          fld("date","Date souhaitée","date",data.aujourdhui,true,whenField("type","planifiee")),fld("quantite","Quantité estimée (kg)","decimal")]];
      case "recolte-edit": {
        const r = get("recoltes",id);
        const operations = [["modifier","Modifier"],["annuler","Annuler la récolte"]];
        if (administration()) operations.push(["refuser","Refuser la récolte"]);
        const fields = [hidden("id",id),sel("operation","Action",operations,"modifier")];
        if (r.type === "planifiee") fields.push(fld("date","Date souhaitée","date",r.dateSouhaitee,true,whenField("operation","modifier")));
        fields.push(fld("quantite","Quantité estimée (kg)","decimal",r.quantiteEstimeeKg,true,whenField("operation","modifier")));
        if (administration()) fields.push(fld("motif","Motif du refus","textarea","",true,whenField("operation","refuser")));
        return ["Gérer la récolte","recolte-modifier",fields];
      }
      case "alerte-new":
        return ["Signaler une alerte","alerte",[sel("verger","Verger",orchards()),
          sel("type","Type",statuses(["maturite_optimale","pluie","ravageurs","autre"])),fld("description","Description","textarea")]];
      case "alerte-treat":
        return ["Traiter l’alerte","alerte-traiter",[hidden("id",id),
          sel("statut","Statut",statuses(["en_cours","traitee","rejetee"])),fld("decision","Décision ou motif","textarea",get("alertes",id).decision),
          {...sel("recolte","Récolte associée",opts(data.recoltes.filter(r => r.vergerRef === get("alertes",id).vergerRef),
            r => `${r.id} · ${date(r.dateSouhaitee)}`),get("alertes",id).recolteRef), required:false}]];
      case "tournee-new": {
        const souhaitee = get("recoltes",id)?.dateSouhaitee ?? data.aujourdhui;
        return ["Planifier une tournée","tournee",[fld("date","Date de la tournée","date",
          souhaitee < data.aujourdhui ? data.aujourdhui : souhaitee),
          sel("chef","Chef d’équipe",opts(accounts("chef_equipe"),c=>c.nom)),checks("recoltes","Récoltes à inclure",harvestOptions(),id),
          checks("ressources","Ressources à la date choisie",resourceOptions())],"Planifier la tournée"];
      }
      case "tournee-progress": {
        const e = get("tournees",id).etape.find(step=>step.recolteRef===detail);
        return ["Enregistrer l’avancement","tournee-suivre",[hidden("id",id),hidden("recolte",detail),
          fld("avancement","Avancement (%)","decimal",e.avancementPct),fld("quantite","Quantité récoltée cumulée (kg)","decimal",e.quantiteRecolteeKg)]];
      }
      case "tournee-cancel":
        return ["Annuler la tournée","tournee-suivre",[hidden("id",id),hidden("operation","annuler")],"Confirmer l’annulation"];
      case "calendrier-new":
        return ["Saisir une disponibilité","calendrier",[sel("ressource","Ressource",resourceOptions()),fld("date","Date","date",data.aujourdhui),
          sel("statut","État",statuses(["disponible","indisponible","en_panne"]))]];
      case "livraison-new":
        return ["Affecter une livraison","livraison",[
          sel("tournee","Tournée terminée",opts(data.tournees.filter(t=>t.statut==="terminee"),t=>`${date(t.date)} · ${t.id}`)),
          sel("benne","Benne",binsOptions()),sel("pressoir","Pressoir",mills()),
          sel("transporteur","Transporteur",opts(accounts("transporteur"),c=>c.nom)),fld("arrivee","Arrivée prévue","datetime-local")]];
      case "livraison-progress": {
        const current = get("livraisons",id).statut;
        const next = {affectee:["en_route"],en_route:["retardee","livree"],retardee:["en_route","livree"]};
        return ["Mettre à jour la livraison","livraison-suivre",[hidden("id",id),sel("statut","Statut",statuses(next[current])),
          fld("motif","Motif du retard","textarea","",true,whenField("statut","retardee"))]];
      }
      case "incident-new":
        return ["Signaler un incident","incident",[hidden("livraison",id),
          sel("type","Type",statuses(["panne","retard","benne_endommagee","autre"])),
          fld("latitude","Latitude","decimal"),fld("longitude","Longitude","decimal"),fld("description","Description","textarea")]];
      case "reception-new":
        return ["Réceptionner une benne","reception",[
          sel("type","Mode de réception",[["planifiee","Avec livraison"],["hors_planning","Hors planning"]],availableShipments().length ? "planifiee" : "hors_planning"),
          sel("livraison","Livraison",opts(availableShipments(),l=>`${name("ressources",l.benneRef)} · ${l.id}`),"",whenField("type","planifiee")),
          sel("benne","Benne",binsOptions(),"",whenField("type","hors_planning")),sel("pressoir","Pressoir",mills(),"",whenField("type","hors_planning")),
          fld("motif","Motif","textarea","",true,whenField("type","hors_planning")),fld("reserve","Réserve éventuelle","textarea","",false)]];
      case "lot-new": {
        const verger = get("vergers",get("recoltes",detail).vergerRef);
        return ["Créer un lot d’olives","lot",[hidden("tournee",id),hidden("recolte",detail),
          sel("parcelle","Parcelle",opts(verger.parcelle,p => p.nom)),fld("poids","Poids récolté du lot (kg)","decimal")]];
      }
      case "chargement-edit":
      case "origine-edit": {
        const horsPlanning = action === "origine-edit";
        const candidats = lotsDisponibles().filter(l => horsPlanning || l.tourneeRef === get("livraisons",id).tourneeRef);
        const fields = [hidden("id",id), hidden("nature",horsPlanning ? "hors_planning" : "livraison"),
          sel("lot","Lot d’olives",opts(candidats,l => `${l.id} · ${origineLot(l)?.nom ?? "—"} · ${kgLot(data.poidsLotDisponible[l.id])} disponibles`)),
          fld("poids","Poids annoncé (kg)","decimal")];
        if (horsPlanning) fields.push(fld("justification","Justification de l’origine","textarea"));
        return [horsPlanning ? "Rattacher l’origine" : "Rattacher le lot","chargement-lot",fields];
      }
      case "ecart-edit": {
        const ligne = data.receptionsLots.find(r => r.id === id);
        return [`${id} · Traiter l’écart de ${kgLot(Math.abs(ligne.ecartKg))}`,"controle-ecart",[hidden("id",id),
          sel("decision","Décision",[["accepte","Accepter le poids pesé"],["refuse","Refuser la réception pour trituration"]]),
          fld("motif","Motif de la décision","textarea")]];
      }
      case "trituration-new": {
        const possibles = receptionsUtilisables();
        const pressoirs = data.pressoirs.filter(p => possibles.some(r => r.pressoirRef === p.id));
        const fields = [sel("pressoir","Huilerie",opts(pressoirs,p => p.nom),pressoirs.length === 1 ? pressoirs[0].id : ""),
          ...possibles.map(r => fld(`portion_${r.id}`,`${h(r.lotRef)} · ${h(r.id)} — maximum ${kgLot(r.poidsDisponibleKg)}`,
            "decimal","",false,whenField("pressoir",r.pressoirRef))),
          fld("huile","Poids d’huile obtenu (kg)","decimal")];
        return ["Enregistrer une trituration","trituration",fields];
      }
      case "pesee-record":
        return ["Enregistrer la pesée","pesee",[hidden("id",id),fld("brut","Poids brut (kg)","decimal"),
          fld("tare","Tare (kg)","decimal"),sel("qualite","Classe de qualité",[["A","A"],["B","B"],["C","C"]]),fld("observation","Observation","textarea","",false)]];
    }
  }

  function drawField(f) {
    if (f.kind === "hidden") return `<input type="hidden" name="${f.name}" value="${h(f.value)}">`;
    if (f.kind === "checks") return `<fieldset><legend>${f.label}</legend>${f.options.map(([v,l]) =>
      `<label><input type="checkbox" name="${f.name}" value="${h(v)}"${v === f.value ? " checked" : ""}> ${h(l)}<small></small></label>`).join("") || "<small>Aucune option disponible.</small>"}</fieldset>`;
    const required = f.required === false ? "" : "required";
    const condition = f.show ? `data-controller="${f.show[0]}" data-value="${f.show[1]}"` : "";
    const accessible = `aria-labelledby="label-${f.name}"`;
    let input;
    if (f.kind === "select") {
      input = `<select name="${f.name}" ${accessible} ${required}><option value="">${f.options.length ? "Sélectionner…" : "Aucune option disponible"}</option>
        ${f.options.map(([v,l])=>`<option value="${h(v)}" ${f.value===v?"selected":""}>${h(l)}</option>`).join("")}</select>`;
    } else if (f.kind === "textarea") {
      input = `<textarea name="${f.name}" ${accessible} ${required}>${h(f.value)}</textarea>`;
    } else if (f.kind === "password") {
      input = `<input type="password" name="${f.name}" autocomplete="new-password" minlength="12" maxlength="256" ${accessible} ${required}>`;
    } else {
      const type = f.kind === "decimal" ? 'text" inputmode="decimal' : f.kind;
      input = `<input type="${type}" name="${f.name}" value="${h(f.value)}" ${accessible} ${required}>`;
    }
    return `<label ${condition}><span id="label-${f.name}">${f.label}</span>${input}</label>`;
  }

  function conditions() {
    for (const wrapper of form.querySelectorAll("[data-controller]")) {
      wrapper.hidden = form.elements[wrapper.dataset.controller].value !== wrapper.dataset.value;
      wrapper.querySelector("input,select,textarea").disabled = wrapper.hidden;
    }
  }

  function poidsRecu(pressoir,jour) {
    return data.receptions.filter(r => r.heureArrivee.slice(0,10) === jour &&
      (r.pressoirRef ?? get("livraisons",r.livraisonRef)?.pressoirRef) === pressoir)
      .reduce((total,r) => total + Number(r.pesee?.poidsNetKg ?? 0),0);
  }

  function capaciteRestante(capacite,poids) {
    return Math.max(0,Number(capacite.capaciteKg)-poids);
  }

  function actualiserPlanification() {
    const jour = form.elements.date.value;
    const actives = data.tournees.filter(t => t.date === jour && !["annulee","terminee"].includes(t.statut));
    const conflits = [];

    for (const option of form.elements.chef.options) {
      if (!option.value) continue;
      const chef = get("comptes",option.value);
      const occupe = actives.some(t => t.chefEquipeRef === chef.id);
      option.textContent = occupe ? `${chef.nom} — déjà affecté` : chef.nom;
      option.disabled = occupe && !option.selected;
      if (occupe && option.selected) conflits.push(`${chef.nom} est déjà affecté à une tournée ce jour-là.`);
    }

    let disponibles = 0;
    for (const input of form.querySelectorAll('input[name="ressources"]')) {
      const ressource = get("ressources",input.value);
      const statut = data.calendrier.find(j => j.date === jour && j.ressourceRef === ressource.id)?.statut ?? ressource.statut;
      const tournee = actives.find(t => t.affectation?.some(a => a.ressourceRef === ressource.id));
      const motif = statut !== "disponible" ? labels[statut] : tournee ? `Affectée à ${tournee.id}` : "";
      input.disabled = !jour || Boolean(motif && !input.checked);
      input.closest("label").querySelector("small").textContent = jour ? ` — ${motif || "Disponible"}` : "";
      if (motif && input.checked && jour) conflits.push(`${ressource.libelle} — ${motif}.`);
      if (!motif && jour) disponibles++;
    }

    const estimation = [...form.querySelectorAll('input[name="recoltes"]:checked')]
      .reduce((total,input) => total + Number(get("recoltes",input.value).quantiteEstimeeKg),0);
    const capacites = data.pressoirs.map(pressoir => {
      const publiee = data.capacites.find(c => c.date === jour && c.pressoirRef === pressoir.id);
      const reste = publiee ? capaciteRestante(publiee,poidsRecu(pressoir.id,jour)) : null;
      return {pressoir,reste};
    });
    const connues = capacites.filter(c => c.reste !== null);
    const ecartCapacite = estimation > 0 && connues.length > 0 && connues.every(c => c.reste < estimation);
    const message = !jour ? "Choisissez une date pour consulter les disponibilités."
      : !connues.length ? "Aucune capacité publiée pour cette date. Vérifiez auprès du pressoir."
      : ecartCapacite ? "La quantité estimée dépasse la capacité restante de chaque pressoir qui a publié sa capacité." : "";

    form.querySelector("#planning-resources").textContent = jour
      ? `${disponibles} ressource${disponibles === 1 ? "" : "s"} disponible${disponibles === 1 ? "" : "s"}.` : "";
    form.querySelector("#planning-capacity").innerHTML = jour ? capacites.map(c => row(
      h(c.pressoir.nom),c.reste === null ? "Capacité non publiée" : `${kg(c.reste)} restants`,"")).join("") : "";
    form.querySelector("#planning-estimate").textContent = estimation > 0 ? `Récoltes sélectionnées · ${kg(estimation)} estimés` : "";
    form.querySelector("#planning-advice").textContent = message;
    const warning = form.querySelector("#planning-conflicts");
    warning.textContent = conflits.length ? `Conflit d’affectation. ${conflits.join(" ")}` : "";
    return conflits.length > 0;
  }

  function openDialog(button) {
    const config = formConfig(button.dataset.action, button.dataset.id, button.dataset.detail);
    if (!config) return;
    const [title, action, fields, caption = "Enregistrer"] = config;
    activeForm = {action, fields};
    document.querySelector("#dialog-title").textContent = title;
    const fieldArea = document.querySelector("#fields");
    fieldArea.innerHTML = fields.map(drawField).join("");
    if (button.dataset.action === "compte-new") {
      form.elements.id.maxLength = 64;
      form.elements.id.pattern = "[A-Za-z_][A-Za-z0-9_\\-]{0,63}";
      form.elements.id.title = "Commencez par une lettre ou un tiret bas. Utilisez ensuite des lettres, chiffres, tirets ou tirets bas.";
    }
    if (action === "tournee") {
      form.elements.date.min = data.aujourdhui;
      fieldArea.insertAdjacentHTML("beforeend",`
        <p id="planning-resources" class="muted" role="status"></p>
        <p id="planning-conflicts" class="danger-text" role="status" tabindex="-1"></p>
        <section class="planning-capacity" aria-labelledby="planning-capacity-title">
          <h3 id="planning-capacity-title">Capacité restante au pressoir</h3>
          <p class="muted">La capacité publiée est diminuée des poids déjà réceptionnés.</p>
          <div id="planning-capacity"></div>
          <p id="planning-estimate"></p>
          <p id="planning-advice" class="planning-advice" role="status"></p>
        </section>`);
      actualiserPlanification();
    }
    submit.textContent = caption;
    formError.textContent = "";
    conditions();
    modal.showModal();
  }

  async function request(path, options) {
    const response = await fetch(path, options);
    if (!response.ok) {
      const {error} = await response.json().catch(()=>({error:"Le serveur a renvoyé une erreur."}));
      throw Object.assign(new Error(error),{status:response.status});
    }
    return response;
  }

  async function load() {
    try {
      data = await (await request("/api/etat")).json();
      navigation.hidden = false;
      session.hidden = false;
      loginPanel.hidden = true;
      ui.hidden = false;
      document.querySelector("#account-name").textContent = data.utilisateur.nom;
      document.querySelector("#connection").textContent = "Service connecté";
      render();
    } catch (error) {
      if (error.status !== 401) throw error;
      afficherConnexion();
    }
  }

  function afficherConnexion(message = "") {
    data = null;
    activeForm = null;
    ui.replaceChildren();
    ui.hidden = true;
    session.hidden = true;
    navigation.hidden = true;
    loginPanel.hidden = false;
    document.querySelector("#account-name").textContent = "";
    document.querySelector("#connection").textContent = "Session fermée";
    loginForm.reset();
    loginError.textContent = message;
  }

  loginForm.addEventListener("submit", async event => {
    event.preventDefault();
    const button = loginForm.querySelector("button");
    button.disabled = true;
    loginError.textContent = "";
    try {
      await request("/api/connexion", {method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify(Object.fromEntries(new FormData(loginForm)))});
      loginForm.reset();
      await load();
    } catch (error) {
      loginError.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });

  document.querySelector("#logout").addEventListener("click", async () => {
    try {
      await request("/api/deconnexion", {method:"POST",headers:{"Content-Type":"application/json"},body:"{}"});
      afficherConnexion();
      location.hash = "";
    } catch (error) {
      if (error.status === 401) afficherConnexion(error.message);
      else notify(error.message);
    }
  });

  function notify(message) {
    notice.textContent = message;
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(()=>{notice.textContent="";},4200);
  }

  ui.addEventListener("click", event => {
    const action = event.target.closest("[data-action]");
    if (action && data) openDialog(action);
  });
  ui.addEventListener("input", event => {
    if (event.target.id !== "lot-search") return;
    const normalize = text => text.normalize("NFD").replace(/\p{M}/gu,"").toLocaleLowerCase("fr");
    const query = normalize(event.target.value.trim());
    const rows = [...ui.querySelectorAll("#lot-results tbody tr")];
    for (const row of rows) {
      const lotAndOrigin = `${row.cells[0].textContent} ${row.cells[1].textContent}`;
      row.hidden = !normalize(lotAndOrigin).includes(query);
    }
    ui.querySelector("#no-lot-results").textContent = query && rows.length && rows.every(row => row.hidden)
      ? "Aucun lot ne correspond à cette recherche." : "";
  });
  modal.addEventListener("click", event => {
    if (event.target.closest("[data-close]") && !submit.disabled) modal.close();
  });
  modal.addEventListener("cancel", event => {
    if (submit.disabled) event.preventDefault();
  });
  form.addEventListener("change", () => {
    conditions();
    if (activeForm.action === "tournee") actualiserPlanification();
  });
  form.addEventListener("submit", async event => {
    event.preventDefault();
    if (activeForm.action === "tournee" && actualiserPlanification()) {
      form.querySelector("#planning-conflicts").focus();
      return;
    }
    submit.disabled = true;
    formError.textContent = "";
    const values = new FormData(form);
    const payload = Object.fromEntries(values);
    for (const f of activeForm.fields.filter(f=>f.kind==="checks")) payload[f.name] = values.getAll(f.name);
    if (activeForm.action === "trituration") {
      payload.apports = Object.fromEntries([...values]
        .filter(([cle,poids]) => cle.startsWith("portion_") && poids.trim())
        .map(([cle,poids]) => [cle.slice("portion_".length),poids]));
      for (const key of Object.keys(payload).filter(k => k.startsWith("portion_"))) delete payload[key];
    }
    try {
      const fromDashboard = location.hash === "" || location.hash === "#accueil";
      const lot = fromDashboard && activeForm.action === "controle-ecart"
        ? data.receptionsLots.find(r => r.id === payload.id)?.lotRef : null;
      await request(`/api/${activeForm.action}`, {method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(payload)});
      modal.close();
      notify("Les données ont été enregistrées.");
      await load();
      if (lot && (location.hash === "" || location.hash === "#accueil")) location.hash = lotRoute(lot);
    } catch (error) {
      if (error.status === 401) {
        if (modal.open) modal.close();
        afficherConnexion(error.message);
      } else if (modal.open) formError.textContent = error.message;
      else notify(error.message);
    } finally {
      submit.disabled = false;
    }
  });

  window.addEventListener("hashchange",()=>render(true));
  load().catch(error => {
    ui.setAttribute("aria-busy","false");
    ui.textContent = error.message;
    document.querySelector("#connection").textContent = "Service indisponible";
  });
})();
