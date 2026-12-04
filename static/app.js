(()=>{
  "use strict";

  const ui = document.querySelector("#view");
  const modal = document.querySelector("#dialog");
  const form = document.querySelector("#dialog-form");
  const submit = document.querySelector("#submit");
  const formError = document.querySelector("#form-error");
  const notice = document.querySelector("#notice");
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
    poids_conforme:"Poids conforme", ecart_accepte:"Écart accepté", ecart_refuse:"Écart refusé"
  };
  const demands = ["planifiee", "urgente"];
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
      <div class="dashboard-grid">${panel("Récoltes récentes", recent.length
        ? recent.map(r => row(h(name("vergers",r.vergerRef)), `${date(r.dateSouhaitee)} · ${kg(r.quantiteEstimeeKg)} estimés`, badge(r.statut))).join("")
        : empty(), link("#recoltes", "Toutes les récoltes"))}
      ${panel("Collecte par verger", `<p class="muted">Quantités déclarées sur le terrain</p>${bars ? `<div class="bars">${bars}</div>` : empty()}`)}</div>`;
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
    return heading("Récoltes", "Déclarez les demandes et suivez leur statut.", activate("recolte-new", "＋ Déclarer une récolte")) +
      panel("Demandes de récolte",table(["Verger","Type","Date souhaitée","Poids estimé","Statut","Actions"],
        [...data.recoltes].reverse().map(r => [
          `${h(name("vergers", r.vergerRef))}<br><small>${h(r.id)}${data.alertes.filter(a => a.recolteRef === r.id).map(a => ` · Alerte ${h(a.id)}`).join("")}</small>`,
          h(labels[r.type]), date(r.dateSouhaitee),
          kg(r.quantiteEstimeeKg), `${badge(r.statut)}${r.motifRefus ? `<br><small>${h(r.motifRefus)}</small>` : ""}`,
          demands.includes(r.statut) ? `<div class="actions">${activate("recolte-edit","Gérer",r.id)}</div>` : "—"])));
  }

  function tournees() {
    return heading("Tournées", "Planifiez les collectes et suivez les quantités sur le terrain.", activate("tournee-new", "＋ Planifier une tournée")) +
      `<div class="cards">${[...data.tournees].reverse().map(t => `<section class="panel card">
        <div class="panel-head"><h2>${date(t.date)}</h2>${badge(t.statut)}</div><p class="muted">${h(name("comptes",t.chefEquipeRef))} · ${h(t.id)}</p>
        <h3 class="subsection">Étapes</h3>${t.etape.map(e => {
          const harvest = get("recoltes",e.recolteRef);
          const canUpdate = ["planifiee","en_cours","en_attente"].includes(t.statut) && e.statut !== "terminee";
          return row(h(name("vergers",harvest?.vergerRef)),`${amount(e.avancementPct)} % · ${kg(e.quantiteRecolteeKg)}`,
            canUpdate ? activate("tournee-progress","Avancement",t.id,e.recolteRef) : badge(e.statut));
        }).join("")}<p class="muted">${(t.affectation ?? []).map(a => h(name("ressources",a.ressourceRef))).join(" · ") || "Ressources à définir"}</p>
        ${["planifiee","en_attente"].includes(t.statut) ? `<div class="card-actions">${activate("tournee-cancel","Annuler la tournée",t.id)}</div>` : ""}</section>`).join("") || empty()}</div>`;
  }

  function alertes() {
    return heading("Alertes terrain", "Signalez un problème ou une maturité optimale.", activate("alerte-new","＋ Signaler une alerte")) +
      `<div class="cards">${[...data.alertes].reverse().map(a => `<section class="panel card"><div class="panel-head"><h2>${h(labels[a.type])}</h2>${badge(a.statut)}</div>
        <p class="muted">${h(name("vergers",a.vergerRef))} · ${when(a.horodatage)}</p><p class="subsection">${h(a.description)}</p>
        ${a.decision ? `<p><strong>Décision</strong> ${h(a.decision)}</p>` : ""}
        ${a.recolteRef ? `<p><a href="#recoltes">Récolte ${h(a.recolteRef)}</a></p>` : ""}
        <div class="card-actions">${["nouvelle","en_cours"].includes(a.statut) ? activate("alerte-treat","Traiter l’alerte",a.id) : ""}
        <a class="btn quiet" href="/api/alerte?id=${encodeURIComponent(a.id)}">Télécharger l’alerte XML</a></div></section>`).join("") || empty()}</div>`;
  }

  function logistique() {
    return heading("Logistique", "Consultez le matériel, les disponibilités et les livraisons.") +
      `<div class="dashboard-grid">${panel("Parc de ressources",table(["Ressource","Type","État"],data.ressources.map(r => [
        h(r.libelle), `${h(labels[r.tag])}${r.capaciteKg ? ` · ${kg(r.capaciteKg)}` : ""}`, badge(r.statut)])))}
      ${panel("Calendrier", table(["Date","Ressource","État"],[...data.calendrier].sort((a,b)=>b.date.localeCompare(a.date)).map(r =>
        [date(r.date),h(name("ressources",r.ressourceRef)),badge(r.statut)])), activate("calendrier-new","Saisir une disponibilité"))}</div>` +
      panel("Livraisons", table(["Benne","Pressoir","Transporteur","Arrivée prévue","Statut","Actions"],
        [...data.livraisons].reverse().map(l => [h(name("ressources",l.benneRef)),h(name("pressoirs",l.pressoirRef)),
          h(name("comptes",l.transporteurRef)),when(l.heureArriveePrevue),badge(l.statut),
          ["affectee","en_route","retardee"].includes(l.statut) ? `<div class="actions">${activate("livraison-progress","Mettre à jour",l.id)}
          ${["en_route","retardee"].includes(l.statut) ? activate("incident-new","Signaler un incident",l.id) : ""}</div>` : "—"])),
        activate("livraison-new","＋ Affecter une livraison")) +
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
          h(r.pesee?.qualite ?? "—"), r.pesee ? `<a class="btn quiet" href="/api/pesee?id=${encodeURIComponent(r.id)}">Télécharger la pesée XML</a>` :
          activate("pesee-record","Saisir la pesée",r.id)];
      }))) + panel("Capacités publiées",table(["Pressoir","Date","Capacité","Poids net reçu","Reste disponible"],data.capacites.map(c => {
        const weight = received.filter(r => (r.pressoirRef ?? get("livraisons",r.livraisonRef)?.pressoirRef) === c.pressoirRef &&
          r.heureArrivee.slice(0,10) === c.date).reduce((total,r)=>total+Number(r.pesee?.poidsNetKg ?? 0),0);
        return [h(name("pressoirs",c.pressoirRef)),date(c.date),kg(c.capaciteKg),kg(weight),kg(Math.max(0,Number(c.capaciteKg)-weight))];
      })));
  }

  function xml() {
    const first = data.tournees.map(t=>t.date).sort()[0] ?? data.aujourdhui;
    return heading("Échanges XML", "Importez les flux de la coopérative et exportez les données validées.") +
      `<div class="xml-grid">${panel("Importer un flux",`<p class="muted">Référentiels ou données dynamiques au format XML.</p>
        <form id="import-form" class="stack subsection"><label>Document XML <input type="file" name="fichier" accept=".xml,application/xml,text/xml" required></label>
        <div><button class="btn primary">Valider et importer</button></div><p class="danger-text" role="alert"></p></form>`)}
      ${panel("Exporter",`<div class="actions subsection"><a class="btn quiet" href="/api/export">Télécharger la base XML</a><a class="btn quiet" href="/api/schema">Télécharger le XSD</a></div>
        <form id="report-form" class="stack subsection"><h3>Rendement par verger</h3><div class="actions">
        <label>Du <input type="date" name="du" value="${h(first)}" required></label><label>Au <input type="date" name="au" value="${h(data.aujourdhui)}" required></label></div>
        <div><button class="btn primary">Exporter le rapport</button></div><p class="danger-text" role="alert"></p></form>`)}</div>` +
      panel("Journal des imports", table(["Horodatage","Fichier","Flux","Origine","Enregistrements"],[...data.imports].reverse().map(i =>
        [when(i.horodatage),h(i.fichier),h(i.type === "referentiels" ? "Référentiels" : "Données dynamiques"),
          i.empreinte ? "Automatique" : "Manuel",h(i.nombreEnregistrements)])));
  }

  const formatPoidsLot = new Intl.NumberFormat("fr-TN", {maximumFractionDigits: 8});
  const kgLot = value => `${formatPoidsLot.format(value)} kg`;
  const lotsDisponibles = () => data.lots.filter(l => Number(data.poidsLotDisponible[l.id]) > 0);
  const receptionsUtilisables = () => data.receptionsLots.filter(r => Number(r.poidsDisponibleKg) > 0);
  const origineLot = lot => data.vergers.find(v => v.parcelle.some(p => p.id === lot?.parcelleRef));

  function statutReception(ligne, reception) {
    if (!ligne.lotRef) return "origine_a_verifier";
    if (ligne.poidsNetKg === null) return "en_attente";
    if (Number(ligne.ecartKg) === 0) return "poids_conforme";
    if (!reception.controleEcart) return "ecart_a_traiter";
    return reception.controleEcart.decision === "accepte" ? "ecart_accepte" : "ecart_refuse";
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
      return [h(ligne.id), h(ligne.lotRef ?? "—"), h(name("pressoirs", ligne.pressoirRef)),
        ligne.poidsAnnonceKg === null ? "—" : kgLot(ligne.poidsAnnonceKg),
        ligne.poidsNetKg === null ? "—" : kgLot(ligne.poidsNetKg),
        ecart === null ? "—" : `${Number(ecart) > 0 ? "+" : ""}${kgLot(ecart)}`,
        `${badge(statut)}${reception.controleEcart ? `<br><small>${h(reception.controleEcart.motif)}</small>` : ""}`, action];
    });

    return heading("Lots et traçabilité", "Suivez l’origine des olives, de la parcelle à la trituration.") +
      panel("Réceptions et écarts de poids", table(
        ["Réception","Lot","Huilerie","Annoncé","Pesé net","Écart","Contrôle","Action"], arrivees)) +
      panel("Lots d’olives", table(["Lot","Parcelle","Récolté","Reste à affecter"], data.lots.map(l => {
        const verger = origineLot(l);
        const parcelle = verger?.parcelle.find(p => p.id === l.parcelleRef);
        return [h(l.id), `${h(parcelle?.nom ?? l.parcelleRef)} · ${h(verger?.nom ?? "—")}`,
          kgLot(l.poidsRecolteKg), kgLot(data.poidsLotDisponible[l.id])];
      }))) +
      panel("Livraisons à rattacher", table(["Livraison","Benne","Tournée","Action"], aRattacher.map(l =>
        [h(l.id), h(name("ressources", l.benneRef)), h(l.tourneeRef), activate("chargement-edit","Rattacher le lot", l.id)]))) +
      panel("Trituration", table(["Lot d’huile","Huilerie","Origines","Olives utilisées","Huile obtenue","Fiche XML"],
        [...data.triturations].reverse().map(t => [h(t.id), h(name("pressoirs",t.pressoirRef)),
          t.apport.map(a => {
            const ligne = data.receptionsLots.find(r => r.id === a.receptionRef);
            const lot = get("lots", ligne?.lotRef);
            return `${h(lot?.id ?? a.receptionRef)} · ${h(origineLot(lot)?.nom ?? "—")} · ${kgLot(a.poidsKg)}`;
          }).join("<br>"),
          kgLot(t.apport.reduce((total,a) => total + Number(a.poidsKg),0)), kgLot(t.huileKg),
          link(`/api/tracabilite?id=${encodeURIComponent(t.id)}`, "Télécharger la fiche XML")])),
        receptionsUtilisables().length ? activate("trituration-new","Enregistrer une trituration") : "") +
      panel("Étapes récoltées", table(["Verger","Date","Récolté","Affecté aux lots","Action"], etapes));
  }

  const pages = {accueil:dashboard, vergers, recoltes, tournees, alertes, logistique, pressoir, lots, xml};

  function render(scroll = false) {
    const target = location.hash.slice(1);
    const page = Object.hasOwn(pages, target) ? target : "accueil";
    for (const item of document.querySelectorAll("nav a")) {
      if (item.hash === `#${page}`) item.setAttribute("aria-current","page");
      else item.removeAttribute("aria-current");
    }
    if (data) {
      ui.innerHTML = pages[page]();
      ui.setAttribute("aria-busy","false");
    }
    if (scroll) window.scrollTo(0,0);
  }

  const opts = (records, label) => records.map(r => [r.id, label(r)]);
  const statuses = list => list.map(x => [x,labels[x]]);
  const harvestOptions = () => opts(awaiting(), r => `${name("vergers",r.vergerRef)} · ${labels[r.type]} · ${kg(r.quantiteEstimeeKg)}`);
  const orchards = () => opts(data.vergers, r => r.nom);
  const mills = () => opts(data.pressoirs, r => r.nom);
  const resourceOptions = () => opts(data.ressources, r => r.libelle);
  const binsOptions = () => opts(bins(),r => r.libelle);
  const sel = (name, label, options, value = "", show) => ({kind:"select",name,label,options,value,show});
  const fld = (name, label, kind = "text", value = "", required = true, show) => ({name,label,kind,value,required,show});
  const checks = (name,label,options) => ({name,label,options,kind:"checks"});
  const hidden = (name,value) => ({name,value,kind:"hidden"});
  const whenField = (controller, value) => [controller,value];

  function formConfig(action, id, detail) {
    switch (action) {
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
        const fields = [hidden("id",id),sel("operation","Action",[["modifier","Modifier"],["annuler","Annuler la récolte"],["refuser","Refuser la récolte"]],"modifier")];
        if (r.type === "planifiee") fields.push(fld("date","Date souhaitée","date",r.dateSouhaitee,true,whenField("operation","modifier")));
        fields.push(fld("quantite","Quantité estimée (kg)","decimal",r.quantiteEstimeeKg,true,whenField("operation","modifier")),
          fld("motif","Motif du refus","textarea","",true,whenField("operation","refuser")));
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
      case "tournee-new":
        return ["Planifier une tournée","tournee",[fld("date","Date","date",data.aujourdhui),
          sel("chef","Chef d’équipe",opts(accounts("chef_equipe"),c=>c.nom)),checks("recoltes","Récoltes à inclure",harvestOptions()),
          checks("ressources","Ressources à affecter",resourceOptions())]];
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
        return [`Traiter l’écart de ${kgLot(Math.abs(ligne.ecartKg))}`,"controle-ecart",[hidden("id",id),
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
      `<label><input type="checkbox" name="${f.name}" value="${h(v)}"> ${h(l)}</label>`).join("") || "<small>Aucune option disponible.</small>"}</fieldset>`;
    const required = f.required === false ? "" : "required";
    const condition = f.show ? `data-controller="${f.show[0]}" data-value="${f.show[1]}"` : "";
    const accessible = `aria-labelledby="label-${f.name}"`;
    let input;
    if (f.kind === "select") {
      input = `<select name="${f.name}" ${accessible} ${required}><option value="">${f.options.length ? "Sélectionner…" : "Aucune option disponible"}</option>
        ${f.options.map(([v,l])=>`<option value="${h(v)}" ${f.value===v?"selected":""}>${h(l)}</option>`).join("")}</select>`;
    } else if (f.kind === "textarea") {
      input = `<textarea name="${f.name}" ${accessible} ${required}>${h(f.value)}</textarea>`;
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

  function openDialog(button) {
    const config = formConfig(button.dataset.action, button.dataset.id, button.dataset.detail);
    if (!config) return;
    const [title, action, fields, caption = "Enregistrer"] = config;
    activeForm = {action, fields};
    document.querySelector("#dialog-title").textContent = title;
    document.querySelector("#fields").innerHTML = fields.map(drawField).join("");
    submit.textContent = caption;
    formError.textContent = "";
    conditions();
    modal.showModal();
  }

  async function request(path, options) {
    const response = await fetch(path, options);
    if (!response.ok) {
      const {error} = await response.json().catch(()=>({error:"Le serveur a renvoyé une erreur."}));
      throw new Error(error);
    }
    return response;
  }

  async function load() {
    data = await (await request("/api/etat")).json();
    document.querySelector("#connection").textContent = "BaseX connecté";
    render();
  }

  function notify(message) {
    notice.textContent = message;
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(()=>{notice.textContent="";},4200);
  }

  ui.addEventListener("click", event => {
    const action = event.target.closest("[data-action]");
    if (action && data) openDialog(action);
  });
  modal.addEventListener("click", event => {
    if (event.target.closest("[data-close]") && !submit.disabled) modal.close();
  });
  modal.addEventListener("cancel", event => {
    if (submit.disabled) event.preventDefault();
  });
  form.addEventListener("change", conditions);
  form.addEventListener("submit", async event => {
    event.preventDefault();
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
      await request(`/api/${activeForm.action}`, {method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(payload)});
      modal.close();
      notify("Les données ont été enregistrées.");
      await load();
    } catch (error) {
      if (modal.open) formError.textContent = error.message;
      else notify(error.message);
    } finally {
      submit.disabled = false;
    }
  });

  ui.addEventListener("submit", async event => {
    event.preventDefault();
    const form = event.target;
    const values = new FormData(form);
    const errorBox = form.querySelector("[role=alert]");
    const button = form.querySelector("button");
    button.disabled = true;
    errorBox.textContent = "";
    try {
      if (form.id === "import-form") {
        const file = values.get("fichier");
        await request("/api/import", {method:"POST",headers:{"Content-Type":"application/xml","X-Filename":encodeURIComponent(file.name)},body:file});
        notify("Le document XML a été validé et importé.");
        await load();
      } else {
        const response = await request(`/api/rapport?${new URLSearchParams(values)}`);
        const url = URL.createObjectURL(await response.blob());
        Object.assign(document.createElement("a"),{href:url,download:"rendements.xml"}).click();
        setTimeout(()=>URL.revokeObjectURL(url),1000);
        notify("Le rapport XML est prêt.");
      }
    } catch (error) {
      errorBox.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });

  window.addEventListener("hashchange",()=>render(true));
  load().catch(error => {
    ui.setAttribute("aria-busy","false");
    ui.textContent = error.message;
    document.querySelector("#connection").textContent = "BaseX indisponible";
  });
})();
