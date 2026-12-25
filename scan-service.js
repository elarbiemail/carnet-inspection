/* Lecture d'un tableau de service photographié ou scanné — moteur commun des carnets web, Android, Mac et d'iNSPECTAPP.
   L'image est lue par un moteur de vision (consigne : PROMPT) ; ce module transforme sa réponse en données propres
   (créneaux d'emploi du temps), la recoupe avec le récapitulatif de la fiche et signale ce qui reste à vérifier.
   Rien n'est enregistré ici : l'inspecteur relit et confirme. JavaScript ES5, sans dépendance. */
var ScanTS = (function(){
  var VERSION = 3;
  var JOURS = ['Lundi','Mardi','Mercredi','Jeudi','Vendredi','Samedi'];
  var A_VERIFIER = ' (à vérifier)';
  var PROMPT = [
    "Cette image est une page de la fiche d'un(e) enseignant(e) marocain(e) (الورقة الشخصية, جدول الحصص ou tableau de service), imprimée et remplie à la main, en arabe et en français.",
    "Réponds UNIQUEMENT par un objet JSON, sans commentaire :",
    '{"rotation":0,"nom":"","nomAr":"","ppr":"","etablissement":"","matiere":"","recap":[{"classe":"","heures":0}],"totalHeures":0,"colonnes":["08:00-09:00"],"horaire":[{"jour":"Lundi","debut":"08:00","fin":"09:00","classe":"","salle":"","sur":true}]}',
    "- rotation : 0 si la page est à l'endroit ; sinon 90, 180 ou 270, l'angle dont il faut la tourner dans le sens des aiguilles d'une montre pour la remettre à l'endroit.",
    "- nom (lettres latines), nomAr (arabe), ppr (رقم التأجير, chiffres), etablissement (المؤسسة), matiere (المادة).",
    "- recap : tableau « موجز / مجمل جدول الحصص » : chaque classe (القسم) et son nombre d'heures (عدد الساعات) ; totalHeures : total des heures effectuées (المنجزة).",
    "- colonnes : les horaires écrits en tête des colonnes du tableau « جدول الحصص », recopiés de GAUCHE à DROITE tels qu'ils apparaissent. Ce tableau est le plus souvent orienté de droite à gauche : la première heure est alors à DROITE, à côté de la colonne des jours.",
    "- horaire : un objet par case occupée de ce tableau (une ligne par jour : الاثنين Lundi, الثلاثاء Mardi, الأربعاء Mercredi, الخميس Jeudi, الجمعة Vendredi, السبت Samedi). Lis l'heure dans l'en-tête de la colonne, au-dessus de la case. Si des heures sont ajoutées à la main au-dessus de l'en-tête imprimé (par exemple 8:00, 12:00, 14:00, 18:00 au-dessus d'une grille 8:30-12:30 / 14:30-18:30), ce sont elles qui valent : décale toutes les heures en conséquence. Une classe écrite à cheval sur deux colonnes occupe les deux heures : donne deux objets. Le petit code sous la classe (S12, ق4…) est la salle. « دعم » = Soutien.",
    "- Recopie les classes telles qu'elles sont écrites (TC SF4, 1BAC LSH2, 3AC5, 2/3…). « sur » = false si la case est difficile à lire. Une case vide, barrée ou hachurée n'apparaît pas. N'invente rien : laisse vide ce qui est absent."
  ].join('\n');

  function str(x){ return x===null || x===undefined || typeof x==='object' ? '' : String(x); }
  function trim(s){ return str(s).replace(/[\u200e\u200f\u202a-\u202e]/g,'').replace(/\s+/g,' ').replace(/^\s+|\s+$/g,''); }
  function chiffres(s){ return str(s).replace(/[\u0660-\u0669]/g, function(c){ return String(c.charCodeAt(0)-0x660); }).replace(/[\u06f0-\u06f9]/g, function(c){ return String(c.charCodeAt(0)-0x6f0); }); }
  function plain(s){
    var from = 'àâäáãéèêëíìîïóòôöõúùûüçñ', to = 'aaaaaeeeeiiiiooooouuuucn', o = '';
    s = chiffres(s).toLowerCase();
    for(var i=0;i<s.length;i++){ var k = from.indexOf(s.charAt(i)); o += k<0 ? s.charAt(i) : to.charAt(k); }
    return o;
  }
  function arabe(s){ return str(s).replace(/[\u064b-\u065f\u0670\u0640]/g,'').replace(/[أإآٱ]/g,'ا').replace(/ى/g,'ي').replace(/ة/g,'ه').replace(/ؤ/g,'و').replace(/ئ/g,'ي'); }
  function isArr(x){ return Object.prototype.toString.call(x)==='[object Array]'; }
  function isObj(x){ return !!x && typeof x==='object' && !isArr(x); }
  function pick(o, noms){ for(var i=0;i<noms.length;i++){ var v = o ? o[noms[i]] : null; if(v!==null && v!==undefined && v!=='') return v; } return ''; }

  /* ---- JSON tolérant : texte autour, blocs ```json, virgules en trop, réponse coupée ---- */
  function extraire(txt){
    var s = str(txt).replace(/<think>[\s\S]*?<\/think>/gi,'').replace(/```[a-z]*/gi,'').replace(/[\u201c\u201d]/g,'"');
    var i = s.search(/[\[{]/); if(i<0) return null;
    s = s.slice(i);
    var pile = [], q = false, esc = false, fin = -1, bons = [];
    for(var k=0;k<s.length;k++){ var c = s.charAt(k);
      if(q){ if(esc) esc = false; else if(c==='\\') esc = true; else if(c==='"') q = false; continue; }
      if(c==='"') q = true;
      else if(c==='{'||c==='[') pile.push(c==='{' ? '}' : ']');
      else if(c==='}'||c===']'){ pile.pop(); if(!pile.length){ fin = k; break; } bons.push([k, pile.slice().reverse().join('')]); }
    }
    function essai(t){ try{ return JSON.parse(t); }catch(e){} try{ return JSON.parse(t.replace(/,\s*([}\]])/g,'$1').replace(/[\u0000-\u001f]+/g,' ')); }catch(e2){ return null; } }
    if(fin>=0){ var r = essai(s.slice(0, fin+1)); if(r) return r; }
    for(var b=bons.length-1, n=0; b>=0 && n<40; b--, n++){ var v = essai(s.slice(0, bons[b][0]+1)+bons[b][1]); if(v){ if(isObj(v)) v._coupe = true; return v; } }
    return null;
  }

  /* ---- Jours, heures ---- */
  var J_AR = [/اثنين|الاتنين/, /ثلاثاء|تلاتاء|ثلاتاء/, /اربعاء/, /خميس/, /جمعه/, /سبت/];
  var J_FR = [/^lun|^mon/, /^mar|^tue/, /^mer|^wed/, /^jeu|^thu/, /^ven|^fri/, /^sam|^sat/];
  function jour(s){ var p = plain(s).replace(/[^a-z]/g,''), a = arabe(s); for(var i=0;i<6;i++) if(J_AR[i].test(a) || (p && J_FR[i].test(p))) return i; return -1; }
  function heure(s){ var m = /(\d{1,2})\s*(?:[h:.]\s*(\d{2}))?/i.exec(chiffres(s)); if(!m || +m[1]>23) return -1; var h = +m[1], n = +(m[2]||0); if(n>59) n = 0; if(h>0 && h<7) h += 12; return h*60+n; }
  function plage(s){
    var m = /(\d{1,2}(?:\s*[h:.]\s*\d{0,2})?)\s*(?:-|–|—|à|a|\/|الى|إلى|→|>|\s)\s*(\d{1,2}(?:\s*[h:.]\s*\d{0,2})?)/i.exec(chiffres(s)); if(!m) return null;
    var a = heure(m[1]), b = heure(m[2]); if(a<0 || b<0 || a===b) return null;
    if(b<a){ var t = a; a = b; b = t; }                       /* « 09:00-08:00 » : en-tête lu à l'envers */
    return b-a<=300 ? [a, b] : null;
  }
  function hhmm(m){ var h = Math.floor(m/60), r = m%60; return (h<10?'0':'')+h+':'+(r<10?'0':'')+r; }

  /* ---- Classes et salles ---- */
  function vide(s){ return !/[A-Za-z0-9\u0621-\u064a\u0660-\u0669]/.test(str(s)) || /^(vide|libre|x|null|none|n\/?a|0)$/i.test(trim(s)) || /^[0oO\s:.,;·]+$/.test(trim(s)); }
  function classe(s0, cycle){
    var s = trim(chiffres(s0)), a = arabe(s);
    if(/دعم|داعم|مواكبه|انشط/.test(a) || /soutien|remediation|accompagn|tarl/.test(plain(s))) return 'Soutien';
    if(/[\u0621-\u064a]/.test(s)){
      var n = (/(\d+)\s*$/.exec(a)||[])[1] || '';
      if(/جذع|ج\s*م/.test(a)) s = 'TC '+(/ادب|اداب/.test(a) ? 'L' : /علم|ع/.test(a) ? 'S' : '')+(/خ|فرنس|دولي/.test(a) ? 'F' : '')+n;
      else if(/باك|بكالوريا|ب\b/.test(a)) s = (/ثاني|^\s*2|2\s*باك/.test(a) ? '2BAC ' : '1BAC ')+n;
    }
    s = s.replace(/[°º]/g,'').toUpperCase().replace(/É|È|Ê/g,'E').replace(/_/g,' ');
    var m = /^([1-3])\s*(?:ERE?|EME|ND|E)?\s*(?:ANNEE)?\s*(?:COLLEGE|COLL|ASC|AC|A\.C|C)?\s*[\/\-. ]\s*(\d{1,2})$/.exec(s);
    if(m && (cycle!=='qualifiant' || /COLL|ASC|AC|EME|ERE/.test(s))) return m[1]+'AC'+m[2];
    m = /^([1-3])\s*(?:ERE?|EME)?\s*(APIC|ASC|AC|A\.C)\s*[\/\-. ]*\s*(\d{1,2})$/.exec(s);
    if(m) return m[1]+(m[2]==='APIC' ? 'APIC' : 'AC')+m[3];
    m = /^(TRONC\s*COMMUN|T\.?\s*C\.?|[12I]\s*(?:ERE?|EME|E|ND)?\s*B(?:AC?)?(?![A-Z]*[A-Z]OF))\s*[\/\-. ]*(.*)$/.exec(s);
    if(m){
      var niv = m[1].replace(/[^A-Z0-9]/g,''); niv = niv.charAt(0)==='T' ? 'TC' : (niv.charAt(0)==='2' ? '2BAC' : '1BAC');
      var r = trim(m[2]).replace(/\s*[\/\-.]\s*/g,' ').replace(/\s+(\d{1,2})$/,'$1').replace(/^(\d{1,2})$/,'$1');
      return trim(niv+' '+r);
    }
    return trim(s0);
  }
  function cle(c){ return plain(c).replace(/a verifier/,'').replace(/[^a-z0-9\u0621-\u064a]/g,''); }
  function salle(s){ s = trim(chiffres(s)); if(vide(s)) return ''; return s.replace(/^(?:salle|القاعة|قاعة)\s*(?:n°|:)?\s*/i,'').replace(/^ق\s*/,'Q').slice(0, 14); }
  /* même niveau, même numéro, et une lettre d'écart au plus : « TC SEF4 » et « TC SF4 » */
  function dist(a, b){ var p = [], i, j; for(j=0;j<=b.length;j++) p[j] = j; for(i=1;i<=a.length;i++){ var d = p[0]; p[0] = i; for(j=1;j<=b.length;j++){ var t = p[j]; p[j] = Math.min(p[j]+1, p[j-1]+1, d+(a.charAt(i-1)===b.charAt(j-1)?0:1)); d = t; } } return p[b.length]; }
  function proche(a, b){ a = cle(a); b = cle(b); if(a===b) return true; if(a.length<4 || b.length<4) return false; var na = (/\d+$/.exec(a)||[''])[0], nb = (/\d+$/.exec(b)||[''])[0]; return na===nb && a.slice(0,2)===b.slice(0,2) && dist(a,b)<=1; }

  /* ---- Lecture d'une fiche ---- */
  function creneaux(o, cycle){
    var out = [], rej = 0;
    function add(j, p, c, s, sur){
      if(isObj(c)){ s = s || pick(c, ['salle','room','القاعة']); if(c.sur===false) sur = false; c = pick(c, ['classe','class','groupe','niveau','القسم']); }
      if(vide(c)) return;
      if(j<0 || !p){ rej++; return; }
      out.push({j:j, a:p[0], b:p[1], classe:classe(c, cycle), salle:salle(s), sur:sur!==false && !/\?|vérifier|verifier|illisible/i.test(str(c))});
    }
    function parJour(m, cols){
      for(var k in m) if(Object.prototype.hasOwnProperty.call(m,k)){
        var j = jour(k), v = m[k]; if(j<0) continue;
        if(isArr(v)) for(var i=0;i<v.length;i++){ if(isObj(v[i])) un(v[i], j); else if(cols && cols[i]) add(j, plage(cols[i]), v[i]); else if(!vide(v[i])){ var pp = plage(v[i]); add(j, pp, pp ? str(v[i]).replace(/^[^A-Za-z\u0621-\u064a]*?\d{1,2}[h:.]?\d{0,2}\s*\S{0,3}\s*\d{1,2}[h:.]?\d{0,2}\s*[:|–-]?/,'') : v[i]); } }
        else if(isObj(v)) for(var h in v) if(Object.prototype.hasOwnProperty.call(v,h)) add(j, plage(h), v[h]);
      }
    }
    function un(x, j0){
      if(!isObj(x)) return;
      var j = jour(pick(x, ['jour','day','اليوم'])); if(j<0 && j0!==undefined) j = j0;
      var a = heure(pick(x, ['debut','heure_debut','start','de','من'])), b = heure(pick(x, ['fin','heure_fin','end','a','إلى'])), p = a>=0 && b>=0 && a!==b ? [Math.min(a,b), Math.max(a,b)] : plage(pick(x, ['heures','horaire','plage','creneau','heure']));
      add(j, p, pick(x, ['classe','class','groupe','section','القسم']), pick(x, ['salle','room','القاعة']), x.sur===false || x.incertain===true ? false : true);
    }
    var h = pick(o, ['horaire','emploi_du_temps','emploiDuTemps','creneaux','slots','tableau','grille','جدول_الحصص']);
    if(isArr(h)) for(var i=0;i<h.length;i++) un(h[i]); else if(isObj(h)) parJour(h, isArr(h.colonnes) ? h.colonnes : isArr(o.colonnes) ? o.colonnes : null);
    out.sort(function(x,y){ return x.j-y.j || x.a-y.a; });
    return {s:out, rejets:rej};
  }
  function nombre(x){ var m = /\d+(?:[.,]\d+)?/.exec(chiffres(x)); return m ? +m[0].replace(',','.') : 0; }

  function fiche(o, opts){
    opts = opts || {}; var fp = o.fiche_personnelle || {}, fs = o.fiche_service_et_emploi_du_temps || o.fiche_service || {};
    var cyc = opts.cycle || '', r = o.recapitulatif_horaire || fs.recapitulatif_horaire || {}, recap = o.recap || o.recapitulatif || r.repartition_par_classe || [];
    var f = { rotation: ((Math.round(nombre(o.rotation)/90)*90)%360),
      nom: trim(pick(o,['nom','nomFr','nom_latin']) || fp.nom_prenom_latin), nomAr: trim(pick(o,['nomAr','nom_ar','nom_arabe']) || fp.nom_prenom_arabe || fs.nom_prenom_arabe),
      ppr: chiffres(pick(o,['ppr','matricule','som']) || fp.matricule_numero_tajir).replace(/\D/g,''), etablissement: trim(pick(o,['etablissement','etab']) || fs.etablissement),
      matiere: trim(pick(o,['matiere','discipline'])), recap:[], total: nombre(pick(o,['totalHeures','total_heures','total']) || r.heures_effectuees), horaire:[], alertes:[] };
    if(/[\u0621-\u064a]/.test(f.nom) && !f.nomAr){ f.nomAr = f.nom; f.nom = ''; }
    if(f.ppr.length<4 || f.ppr.length>9) f.ppr = '';
    if(isObj(recap)){ var t = []; for(var k in recap) t.push({classe:k, heures:recap[k]}); recap = t; }
    if(!isArr(recap)) recap = [];
    recap.forEach(function(x){ var c = isObj(x) ? pick(x,['classe','class','القسم']) : x; if(!vide(c)) f.recap.push({classe:classe(c, cyc), heures:nombre(isObj(x) ? pick(x,['heures','nbHeures','h']) : 0)}); });
    var src = {horaire:o.horaire, emploi_du_temps:o.emploi_du_temps || fs.emploi_du_temps, emploiDuTemps:o.emploiDuTemps, creneaux:o.creneaux, slots:o.slots, tableau:o.tableau, grille:o.grille, colonnes:o.colonnes};
    var L = creneaux(src, cyc), S = L.s;
    /* écriture de la classe alignée sur le récapitulatif quand une seule y correspond */
    S.forEach(function(x){ if(x.classe==='Soutien') return; var e = f.recap.filter(function(q){ return cle(q.classe)===cle(x.classe); }), p = e.length ? e : f.recap.filter(function(q){ return proche(q.classe, x.classe); }); if(p.length===1) x.classe = p[0].classe; });
    /* doublons, chevauchements */
    var U = []; S.forEach(function(x){ var y = U[U.length-1]; if(y && y.j===x.j && y.a===x.a && y.b===x.b && cle(y.classe)===cle(x.classe)) return; if(y && y.j===x.j && x.a<y.b){ x.sur = false; y.sur = false; } U.push(x); });
    /* recoupement avec le récapitulatif : heures lues par classe */
    var h = {}, vol = 0, cours = 0;
    U.forEach(function(x){ var k = cle(x.classe), d = (x.b-x.a)/60; h[k] = (h[k]||0)+d; vol += d; if(x.classe!=='Soutien') cours += d; });
    function H(n){ return String(Math.round(n*10)/10).replace('.',',')+' h'; }
    if(U.length && f.recap.length){
      var vus = {};
      f.recap.forEach(function(q){ var k = cle(q.classe); vus[k] = 1; if(!q.heures) return; var n = h[k]||0;
        if(Math.abs(n-q.heures)>0.01){ f.alertes.push(q.classe+' : '+H(n)+' dans la grille, '+H(q.heures)+' dans le récapitulatif.'); U.forEach(function(x){ if(cle(x.classe)===k) x.sur = false; }); } });
      U.forEach(function(x){ if(x.classe!=='Soutien' && !vus[cle(x.classe)]){ x.sur = false; if(!vus['!'+cle(x.classe)]){ vus['!'+cle(x.classe)] = 1; f.alertes.push(x.classe+' : classe absente du récapitulatif.'); } } });
    }
    if(U.length && f.total && Math.abs(f.total-vol)>0.01 && Math.abs(f.total-cours)>0.01) f.alertes.push('Total lu : '+H(vol)+' ; total inscrit sur la fiche : '+H(f.total)+'.');
    if(o._note) f.alertes.push(o._note);
    if(L.rejets) f.alertes.push(L.rejets+' case(s) au jour ou à l\'heure illisible(s) : à ajouter à la main.');
    if(o._coupe) f.alertes.push('Réponse du moteur incomplète : vérifiez les derniers jours.');
    /* heures consécutives de la même classe : une seule séance */
    U.forEach(function(x){ var y = f.horaire[f.horaire.length-1];
      if(y && y._j===x.j && y._b===x.a && cle(y.classe)===cle(x.classe) && (y.salle===x.salle || !x.salle || !y.salle)){ y._b = x.b; y.fin = hhmm(x.b); y.salle = y.salle||x.salle; if(!x.sur) y.sur = false; return; }
      f.horaire.push({jour:JOURS[x.j], debut:hhmm(x.a), fin:hhmm(x.b), classe:x.classe, salle:x.salle, sur:x.sur, _j:x.j, _b:x.b}); });
    f.horaire.forEach(function(x){ delete x._j; delete x._b; });
    f.volume = vol; f.recoupe = !!(U.length && f.recap.length && !f.alertes.length);
    return f;
  }
  /* Réponse d'un moteur (ou fichier JSON) → fiches. */
  function lire(txt, opts){
    var o = isObj(txt) || isArr(txt) ? txt : extraire(txt); if(!o) return [];
    var l = isArr(o) ? (o.length && isObj(o[0]) && pick(o[0],['jour','day']) ? [{horaire:o}] : o) : pick(o, ['fiches','enseignants','dossiers_enseignants','pages']) || [o];
    if(!isArr(l)) l = [o];
    return l.filter(isObj).map(function(x){ return fiche(x, opts); });
  }

  /* ---- Rapprochement avec les fiches enseignant(e)s ---- */
  function mots(s){ return arabe(plain(s)).replace(/[^a-z\u0621-\u064a]+/g,' ').replace(/(^| )(ابو|عبد|بن|ايت|ait|ben|abou|abd|abdel|abdou|bou) /g,'$1$2').split(' ').filter(function(w){ return w.length>1 && w!=='el' && w!=='ال'; }).map(function(w){ return w.replace(/^ال(?=...)/,''); }); }
  function parente(a, b){
    var x = mots(a), y = mots(b); if(!x.length || !y.length) return 0;
    if(x.length>y.length){ var t = x; x = y; y = t; }
    var n = 0, pris = {}; x.forEach(function(w){ var best = 0, k = -1; y.forEach(function(v,i){ if(pris[i]) return; var s = 1-dist(w,v)/Math.max(w.length,v.length); if(s>best){ best = s; k = i; } }); if(best>=0.7){ pris[k] = 1; n += best; } });
    return n/Math.max(x.length, Math.min(y.length, 2));
  }
  /* ens = [{id,nom,nomAr,ppr,etablissementId}] ; ctx = {enseignantId, etablissementId} */
  function rapprocher(f, ens, ctx){
    ctx = ctx || {}; var i, e, best = null, second = 0;
    function r(e, s, sur){ return {id:e.id, nom:e.nom, score:Math.round(s*100)/100, sur:sur}; }
    if(f.ppr) for(i=0;i<ens.length;i++) if(chiffres(ens[i].ppr).replace(/\D/g,'')===f.ppr) return r(ens[i], 1, true);
    for(i=0;i<ens.length;i++){ e = ens[i]; var s = Math.max(parente(f.nom, e.nom), parente(f.nomAr, e.nomAr), f.nomAr ? parente(f.nomAr, e.nom) : 0);
      if(!s) continue; if(ctx.etablissementId && e.etablissementId===ctx.etablissementId) s += 0.05;
      if(!best || s>best.score){ if(best) second = best.score; best = {e:e, score:s}; } else if(s>second) second = s; }
    if(best && best.score>=0.75) return r(best.e, Math.min(1,best.score), best.score>=0.88 && best.score-second>0.1);
    return null;
  }
  /* Pages successives d'un même dossier (identité au recto, emploi du temps au verso) réunies en une fiche. */
  function grouper(pages){
    var out = [];
    function compat(a, b){ if(a.ppr && b.ppr) return a.ppr===b.ppr; if(a.nomAr && b.nomAr) return parente(a.nomAr,b.nomAr)>=0.6; if(a.nom && b.nom) return parente(a.nom,b.nom)>=0.6; return true; }
    pages.forEach(function(p, i){
      p.pages = p.pages || [i]; var y = out[out.length-1];
      if(!p.horaire.length && !p.nom && !p.nomAr && !p.ppr) return;
      if(y && !(y.horaire.length && p.horaire.length) && compat(y, p)){
        ['nom','nomAr','ppr','etablissement','matiere'].forEach(function(k){ if(!y[k]) y[k] = p[k]; });
        if(p.horaire.length){ ['horaire','recap','total','alertes','volume','recoupe'].forEach(function(k){ y[k] = p[k]; }); y.page = p.pages[0]; }
        y.pages = y.pages.concat(p.pages); return;
      }
      p.page = p.pages[0]; out.push(p);
    });
    return out;
  }
  /* À qui est la page ? textes = tout ce qui y est lu (et le nom du fichier). Le PPR prime, puis le nom. */
  function reconnaitre(textes, ens, ctx){
    ctx = ctx || {}; var num = {}, i, k, best = null, sec = 0;
    textes.forEach(function(t){ var n = chiffres(t).replace(/[^0-9]+/g,' ').split(' '), c = chiffres(t).replace(/[\s.\-|\[\]]/g,''); n.concat(c.match(/\d{5,9}/g)||[]).forEach(function(x){ if(x.length>=5) num[x] = 1; }); });
    function r(e, s, sur){ return {id:e.id, nom:e.nom, score:Math.round(s*100)/100, sur:sur}; }
    for(i=0;i<ens.length;i++){ var p = chiffres(ens[i].ppr).replace(/\D/g,''); if(p.length>=5 && num[p]) return r(ens[i], 1, true); }
    var T = []; textes.forEach(function(t){ t = trim(t); if(t.length>120) t = t.slice(0,120); var u = t.replace(/^.*(?:majuscules?\)?|الاسم\s*و?\s*النسب|Nom\s+et\s+Pr[ée]nom)\s*[:.)]*/i,''); u = u.replace(/[_\d]+/g,' ').replace(/feuille|personnelle|pdf|jpe?g|png|tableau|service/gi,' '); if(mots(u).length>=2 && mots(u).length<=7) T.push(u); });
    var pool = {}; textes.forEach(function(t){ mots(t).forEach(function(w){ if(w.length>=4) pool[w] = 1; }); }); pool = Object.keys(pool);
    ens.forEach(function(e){ var s = 0; [e.nom, e.nomAr].forEach(function(n){ var w = mots(n||''); if(w.length<2 || w.join('').length<9) return; var tot = 0; if(w.every(function(x){ var b = 0; pool.forEach(function(y){ if(Math.abs(x.length-y.length)<3) b = Math.max(b, 1-dist(x,y)/Math.max(x.length,y.length)); }); tot += b; return b>=0.74; })) s = Math.max(s, tot/w.length-0.05); });
      [e.nom, e.nomFr, e.nomAr].forEach(function(n){ var w = mots(n||''); if(w.length<2) return; T.forEach(function(t){ var tw = mots(t), pris = {}, tot = 0; w.forEach(function(x){ var b = 0, z = -1; tw.forEach(function(y, q){ if(pris[q]) return; var d = 1-dist(x,y)/Math.max(x.length,y.length); if(d>b){ b = d; z = q; } }); if(b>=0.6){ pris[z] = 1; tot += b; } }); s = Math.max(s, tot/w.length); }); });
      if(s && ctx.etablissementId && e.etablissementId===ctx.etablissementId) s += 0.05; if(!best || s>best.s){ if(best) sec = best.s; best = {e:e, s:s}; } else if(s>sec) sec = s; });
    return best && best.s>=0.72 ? r(best.e, Math.min(1,best.s), best.s>=0.86 && best.s-sec>=0.12) : null;
  }
  /* Pages lues → dossiers. P = [{grille, id, sur, source}] ; une page de grille par dossier, l'identité (recto ou verso) s'y rattache. */
  function assembler(P){
    var out = [], src = {}, ordre = [];
    P.forEach(function(p, i){ var k = String(p.source||''); if(!src[k]){ src[k] = []; ordre.push(k); } src[k].push(i); });
    ordre.forEach(function(k){ var L = src[k], g = L.filter(function(i){ return P[i].grille; });
      function id(l){ var b = null; l.forEach(function(i){ if(P[i].id && (!b || (P[i].sur && !b.sur))) b = {id:P[i].id, sur:!!P[i].sur}; }); return b || {id:'', sur:false}; }
      if(g.length<=1){ var a = id(L); out.push({page:g.length ? g[0] : L[0], pages:L, id:a.id, sur:a.sur, vide:!g.length}); return; }
      var D = g.map(function(i){ return {page:i, pages:[i]}; });
      L.forEach(function(i){ if(P[i].grille) return; var av = null, ap = null; D.forEach(function(d){ if(d.page<i) av = d; if(!ap && d.page>i) ap = d; });
        function m(d){ return !d ? -9 : (P[i].id && P[d.page].id ? (P[i].id===P[d.page].id ? 4 : -3) : 0)+(d.pages.length>1 ? -2 : 0)+(Math.abs(d.page-i)===1 ? 1 : 0); }
        var d = m(av)>m(ap) ? av : ap; if(L[0]===i) d = m(av)>m(ap)+0.5 ? av : ap; if(d) d.pages.push(i); });
      D.forEach(function(d){ var a = id(d.pages); d.id = a.id; d.sur = a.sur; d.pages.sort(function(x,y){ return x-y; }); out.push(d); }); });
    return out;
  }
  /* Créneaux à enregistrer : une case laissée non confirmée garde « (à vérifier) », ce qui la maintient en doute au contrôle. */
  function enregistrer(horaire, matiere){
    return (horaire||[]).filter(function(x){ return !vide(x.classe); }).map(function(x){
      var c = trim(x.classe).replace(/\s*\(à vérifier\)/g,'');
      return {jour:x.jour, debut:x.debut, fin:x.fin, classe:c+(x.sur===false ? A_VERIFIER : ''), salle:trim(x.salle), matiere:trim(x.matiere)||matiere||''};
    });
  }

  /* ==== Lecture hors ligne : mots reconnus avec leur position → grille ====
     mots = [{t:[candidats], x, y, w, h}] en fractions de la page (origine en haut à gauche). */
  var LOOK = {'А':'A','В':'B','С':'C','Е':'E','Н':'H','К':'K','М':'M','О':'O','Р':'P','Т':'T','У':'Y','Х':'X','З':'3','Ѕ':'S','І':'I','Ł':'L','Λ':'A','Σ':'E','Г':'F','Б':'6','Ф':'F','И':'N','П':'N','Л':'A','Ч':'4','Э':'3','Е́':'E','Ʌ':'A','€':'E','$':'S','§':'S','£':'E','|':'1','!':'1','(':'C','¢':'C','©':'C'};
  var GR = ['2QE9RO&','A14IJL/','Z27','B8R63','CGEL6','S58$3','FETPR','Y4V79','O0DQU','HNMKUW','3SZE85','G96','TYFI1','49A','PDF','VUY','1T7','5S6'];
  var PAIRE = {}; GR.forEach(function(g){ for(var i=0;i<g.length;i++) for(var j=0;j<g.length;j++) PAIRE[g.charAt(i)+g.charAt(j)] = 1; });
  function haut(t){ t = str(t).toUpperCase(); var o = '', from = 'ÀÂÄÁÃĄÉÈÊËĘĖÍÌÎÏÓÒÔÖÕÚÙÛÜÇĆČÑŃŚŞŠȘŤŢȚŻŹŽÝŘĞ', to = 'AAAAAAEEEEEEIIIIOOOOOUUUUCCCNNSSSSTTTZZZYRG';
    for(var i=0;i<t.length;i++){ var c = t.charAt(i), k = from.indexOf(c); if(/[\u0300-\u036f]/.test(c)) continue; o += k>=0 ? to.charAt(k) : (LOOK[c]||c); } return o; }
  function cout(a, b){          /* distance d'écriture : les confusions courantes coûtent peu */
    var p = [], i, j; for(j=0;j<=b.length;j++) p[j] = j*0.75;
    for(i=1;i<=a.length;i++){ var d = p[0]; p[0] = i*0.75; for(j=1;j<=b.length;j++){ var t = p[j], x = a.charAt(i-1), y = b.charAt(j-1); p[j] = Math.min(p[j]+0.75, p[j-1]+0.75, d+(x===y ? 0 : PAIRE[x+y] ? 0.4 : 1)); d = t; } }
    return p[b.length];
  }
  function coutDebut(u, k){      /* k au début de u ; ce qui suit (salle, composante) coûte peu */
    var p = [], i, j, best = 99; for(j=0;j<=k.length;j++) p[j] = j*0.75;
    for(i=1;i<=u.length && i<=k.length+3;i++){ var d = p[0]; p[0] = i*0.75; for(j=1;j<=k.length;j++){ var t = p[j], x = u.charAt(i-1), y = k.charAt(j-1); p[j] = Math.min(p[j]+0.75, p[j-1]+0.75, d+(x===y ? 0 : i===1 && j===1 && y==='2' && 'QE9RO&PXFSZKC'.indexOf(x)>=0 ? 0.25 : PAIRE[x+y] ? 0.4 : 1)); d = t; }
      var reste = u.length-i; best = Math.min(best, p[k.length]+(reste ? 0.15+Math.min(0.6, reste*0.1) : 0)); }
    return best;
  }
  var GRAMMAIRE = null;
  function grammaire(){
    if(GRAMMAIRE) return GRAMMAIRE; GRAMMAIRE = [];
    var F = {TC:['SF','SE','S','LSH','LSHF','L','SH','SEF','T'], '1BAC':['SEF','SE','SF','S','SH','LSH','L','SMF','SM','SEG','STE','STM'], '2BAC':['SPF','SP','PCF','PC','SVT','SVTF','SE','SH','LSH','L','SMF','SMA','SMB','SEG','SGC','STE','STM']};
    for(var n in F) F[n].forEach(function(f){ GRAMMAIRE.push(n+f); for(var i=1;i<=9;i++) GRAMMAIRE.push(n+f+i); });
    for(var a=1;a<=3;a++) for(var k=1;k<=9;k++){ GRAMMAIRE.push(a+'AC'+k); GRAMMAIRE.push(a+'APIC'+k); GRAMMAIRE.push(a+'ASC'+k); GRAMMAIRE.push(a+'EMEAC'+k); }
    return GRAMMAIRE;
  }
  function compact(c){ return haut(c).replace(/[^A-Z0-9]/g,''); }
  var DEBUT = /SOUTIEN|SOUT[A-Z]*|S[OE]NT[A-Z]*|SOU[A-Z]{2,}|S0UT[A-Z]*|T\s?[CGLES]\s?(?=[LS5$8]|\d|T|\s|$)|[123IAZLS4]?\s?[B8R]\s?[AB4]\s?[CGLES](?=\s?[A-Z0-9])|[1-3ZIL]\s?(?:E|È)?M?E?\s?A\s?(?:PI|S)?C|[1-3]\s?(?:EM|ER|ÉM|EME|ME)\s?[A-Z\/]|[1-3]\s?\/\s?\d/g;
  /* Classes de collège notées « 2/3 » : la barre est souvent lue « 1 », et un « 1 » à empattement est lu « 4 », « 7 » ou « f ».
     L'écriture se juge sur toute la feuille : aucun niveau 4 n'existe, un « 4 » en tête est donc un « 1 ». */
  var graphie = {on:false, un:false}, TROIS = /^\s*([1-9ILJFTY])\s*[\/1ILJ!]\s*([1-9ILJFTY])\s*$/;
  function trois(t){ return TROIS.exec(haut(str(t).replace(/[|\\]/g,'/')).replace(/[.,;:'"`*]/g,'')); }
  function jugerGraphie(textes, cycle){
    var n = 0, q = 0, k = 0; graphie = {on:false, un:false}; if(cycle==='qualifiant') return;
    textes.forEach(function(t){ t = trim(t); if(!t || t.replace(/\s/g,'').length<2) return; var m = trois(t); if(m){ n++; if(/[4-9FTY]/.test(m[1])) q++; } else if(/BAC|TC|SOUT/i.test(haut(t))) k++; });
    graphie.on = n>=6 && n>2*k; graphie.un = graphie.on && q>=3;
  }
  function morceaux(t){
    if(graphie.on && trois(t)) return [t];
    var ar = /[\u0621-\u064a]/.test(t);
    if(ar){ var a = arabe(chiffres(t)); if(/دعم|داعم|انشط/.test(a)) { var r = a.replace(/دعم/g,' ').replace(/[^0-9\u0621-\u064a]+/g,' ').replace(/^\s+|\s+$/g,''); return r.length>3 && /علوم|دول|ادب/.test(r) ? [r,'دعم'] : ['دعم']; }
      var m = a.match(/(?:ج[\u0621-\u064a]*|[12]\s*(?:باك|ب)?)\s*(?:م\s)?\s*(?:علوم|ادب|اداب|دول[\u0621-\u064a]*)[\u0621-\u064a]*\s*\d?/g); return m || (/[A-Za-z]{2}/.test(t) ? morceaux(t.replace(/[\u0600-\u06ff]+/g,' ')) : [t]); }
    var u = haut(t).replace(/[.,;:'"`*•·~_=<>\[\]{}]/g,' '), pos = [], x; DEBUT.lastIndex = 0;
    while((x = DEBUT.exec(u))){ pos.push(x.index); if(DEBUT.lastIndex===x.index) DEBUT.lastIndex++; }
    if(!pos.length && /^\s*(?:[123ILJ]\s*[\/1I]\s*[1-9]\s*)+$/.test(u)) return u.match(/[123ILJ]\s*[\/1I]\s*[1-9]/g);
    if(!pos.length) return u.replace(/\s/g,'').length>=2 ? [u] : [];
    if(pos[0]>0 && u.slice(0,pos[0]).replace(/[^A-Z0-9]/g,'').length<5) pos[0] = pos[0];
    var out = []; for(var i=0;i<pos.length;i++) out.push(u.slice(pos[i], i+1<pos.length ? pos[i+1] : u.length));
    return out;
  }
  /* un morceau de texte → classe la plus vraisemblable ; connues = {forme compacte: {classe, poids}} */
  function decoder(t, connues, cycle){
    var g3 = graphie.on ? trois(t) : null; if(g3){ var na = /[1-3]/.test(g3[1]) ? g3[1] : '1', nb3 = /[1-9]/.test(g3[2]) ? g3[2] : '1', sf = 0.6; if(graphie.un && /[47]/.test(nb3)){ nb3 = '1'; sf = 0.35; } return {classe:na+'AC'+nb3, c:sf===0.6 && /[1-3]/.test(g3[1]) && /[1-35689]/.test(g3[2]) ? 0 : 0.2, marge:sf}; }
    if(/[\u0621-\u064a]/.test(t)){ var q = classe(t); return q==='Soutien' || /^(TC|[12]BAC|\dAC)/.test(q) ? {classe:q, c:0.4, marge:/\d$/.test(q)||q==='Soutien' ? 0.5 : 0} : null; }
    t = str(t).replace(/\b(?:la\s+)?(?:lecture|langue|exp\.?|expression|orale?|[ée]crite?|communication|commum?\.?|productions?|lexique)\b.*$/i,' ');
    var u = compact(t).replace(/^[E8Z]EMEA/,'2EMEA').replace(/^E([MN]E)A/,'2EMEA'), nm = /^\s*([123ILJ])\s*[\/1I]\s*([1-9])\s*$/.exec(haut(t)); if(nm) return {classe:(/\d/.test(nm[1]) ? nm[1] : '1')+'AC'+nm[2], c:0.2, marge:/\d/.test(nm[1]) ? 0.6 : 0.2};
    if(u.length<2) return null;
    if(/^S[O0E][UN]|^S0U/.test(u) && u.length>=4) return {classe:'Soutien', c:0, marge:1};
    var best = null, sec = null;
    function voir(k, c, poids){ var d = coutDebut(u, k)-poids+(/\d$/.test(k) ? 0 : 0.45); if(!best || d<best.d){ if(best && best.classe!==c) sec = best; best = {d:d, classe:c}; } else if(c!==best.classe && (!sec || d<sec.d)) sec = {d:d, classe:c}; }
    var lk = [], k; for(k in connues) if(k) voir(k, connues[k].classe, connues[k].poids);
    grammaire().forEach(function(g){ var col = /^\d(?:EME)?A/.test(g); if(connues[g] || (cycle==='qualifiant' && col) || (cycle==='college' && !col)) return; voir(g, g, 0); });
    if(!best || best.d>0.36*Math.max(4,Math.min(u.length,9))) return null;
    return {classe:classe(best.classe.replace(/EMEAC/,'AC')), c:Math.max(0,best.d), marge:sec ? sec.d-best.d : 2};
  }
  var MODELES = [[8.5,9.5,10.5,11.5,14,15,16,17],[8,9,10,11,14.5,15.5,16.5,17.5],[8,9,10,11,14,15,16,17],[8.5,9.5,10.5,11.5,14.5,15.5,16.5,17.5],[8,9,10,11,12,14,15,16,17,18],[8.5,9.5,10.5,11.5,12.5,14.5,15.5,16.5,17.5],[8,9,10,11,12,13,14,15,16,17],[9.5,10.5,11.5,12.5,14.5,15.5,16.5,17.5],[8,9,10,11,15,16,17,18]];
  function droite(P){ var n = P.length, sx = 0, sy = 0, sxx = 0, sxy = 0; P.forEach(function(p){ sx += p[0]; sy += p[1]; sxx += p[0]*p[0]; sxy += p[0]*p[1]; }); var d = n*sxx-sx*sx, b = d ? (n*sxy-sx*sy)/d : 0; return [(sy-b*sx)/n, b]; }
  function mediane(a){ a = a.slice().sort(function(x,y){ return x-y; }); return a.length ? a[Math.floor(a.length/2)] : 0; }

  function grille(mots){
    /* en-têtes d'heures */
    var H = [];
    mots.forEach(function(m){ var t = str(m.t[0]); if(t.length>22 || /20\d\d|\d\s*\/\s*\d/.test(t)) return; var r = /^[^\dA-Za-z\u0621-\u064a]*\d{1,2}\s*(?:[h:.]\s*\d{2})?\s*[^\dA-Za-z\u0621-\u064a]{1,4}\s*\d{1,2}\s*(?:[h:.]\s*\d{2})?\D{0,3}$/i.test(chiffres(t)) ? plage(t) : null;
      if(r && r[1]-r[0]===60 && r[0]>=420 && r[1]<=1200) H.push({x:m.x+m.w/2, y:m.y+m.h/2, h:m.h, a:r[0]/60}); });
    if(H.length<2) return null;
    var best = [], i;
    H.forEach(function(p){ var g = H.filter(function(q){ return Math.abs(q.y-p.y)<0.012+Math.abs(q.x-p.x)*0.07; }), n = {}; g.forEach(function(q){ n[q.a] = 1; }); g.n = Object.keys(n).length; if(!best.n || g.n>best.n) best = g; });
    if(best.n<2) return null; H = best;
    var L = droite(H.map(function(p){ return [p.x,p.y]; })), pente = H.length>=3 && best.n>=3 ? L[1] : 0;
    var y0 = L[0]+(pente ? 0 : 0); if(!pente) y0 = mediane(H.map(function(p){ return p.y; }));
    /* bas de la grille : les intitulés « توقيع … » sont sur une même ligne ; leur pente corrige la perspective */
    var B = []; mots.forEach(function(m){ var y = m.y+m.h/2; if(m.w<0.35 && /توقيع|توفيع|تو[قف]ي/.test(arabe(m.t[0])) && y>y0+pente*(m.x+m.w/2)+0.1) B.push([m.x+m.w/2, y]); });
    var bas = null; if(B.length>=2){ var my = mediane(B.map(function(p){ return p[1]; })), B2 = B.filter(function(p){ return Math.abs(p[1]-my)<0.05; }), xs = B2.map(function(p){ return p[0]; }); if(Math.max.apply(null,xs)-Math.min.apply(null,xs)>0.25){ var q = droite(B2); if(Math.abs(q[1])<0.12) bas = q; } }
    function dy(x, y){ var h = y0+pente*x; if(!bas) return y-pente*x; var b = bas[0]+bas[1]*x; return y0+(y-h)/(b-h)*(bas[0]+bas[1]*0.8-y0-pente*0.8); }
    /* jours : la colonne où se concentrent leurs noms */
    var J = [], jx; mots.forEach(function(m){ var t = str(m.t[0]); if(t.length>14) return; var j = jour(t), cx = m.x+m.w/2, y = dy(cx, m.y+m.h/2); if(j<0 || y<y0 || y>y0+0.45) return; J.push([j, y, cx]); });
    if(!J.length) return null;
    jx = mediane(J.map(function(p){ return p[2]; })); J = J.filter(function(p){ return Math.abs(p[2]-jx)<0.04; });
    /* colonnes : meilleur découpage de la journée expliquant la position des en-têtes lus */
    var choix = null;
    MODELES.forEach(function(M, mi){ var P = [], hors = 0; H.forEach(function(p){ var k = M.indexOf(p.a); if(k<0) hors++; else P.push([k, p.x]); });
      if(P.length<2) return; var ref = P.slice(); if(best.n<5) ref.push([-1, jx]); var f = droite(ref); if(Math.abs(f[1])<0.03) return; var e = 0; ref.forEach(function(q){ e += Math.abs(q[1]-f[0]-f[1]*q[0]); }); e = e/ref.length/Math.abs(f[1]);
      var bord = Math.abs((jx-(f[0]-f[1]))/f[1]), sc = e+hors*0.6+(mi<2 ? 0.05 : 0)+mi*0.001+(bord>0.8 ? 0.4 : 0); if(!choix || sc<choix.sc) choix = {sc:sc, M:M, f:f, e:e}; });
    if(!choix || choix.sc>1.5) return null;
    var pas = Math.abs(choix.f[1]), C = choix.M.map(function(a, k){ var v = H.filter(function(p){ return p.a===a; }).map(function(p){ return p.x; }); return {a:a*60, x:v.length ? mediane(v) : choix.f[0]+choix.f[1]*k, lu:v.length>0}; });
    C.sort(function(p,q){ return p.x-q.x; });
    C.forEach(function(c, k){ c.g = k ? (C[k-1].x+c.x)/2 : c.x-pas/2; c.d = k<C.length-1 ? (c.x+C[k+1].x)/2 : c.x+pas/2; });
    var f = null, jn = {}; J.forEach(function(p){ jn[p[0]] = 1; });
    if(Object.keys(jn).length>=2){ f = droite(J); var R = J.filter(function(p){ return Math.abs(p[1]-f[0]-f[1]*p[0])<0.012; }); if(R.length>=2 && R.length<J.length) f = droite(R); if(f[1]<0.012 || f[1]>0.08) f = null; }
    if(!f) return null;
    return {jx:jx, bas:bas, haut:function(x){ return L[0]+pente*x; }, retour:function(x, y){ var h = y0+pente*x; if(!bas) return y+pente*x; var b = bas[0]+bas[1]*x; return h+(y-y0)/(bas[0]+bas[1]*0.8-y0-pente*0.8)*(b-h); }, C:C, pas:pas, ligne:function(j){ return f[0]+f[1]*j; }, dj:f[1], dy:dy, y0:y0, modele:choix.M};
  }

  /* Heures ajoutées à la main au-dessus de l'en-tête imprimé (8:00 … 12:00 14:00 … 18:00) : elles remplacent celles de la grille. */
  function decalage(mots, G){
    var r = ((G.C[0].a%60)+60)%60, vues = {0:{}, 30:{}}, n = {0:0, 30:0};
    if(!G.C.every(function(c){ return c.a%60===r; }) || (r!==0 && r!==30)) return 0;
    mots.forEach(function(m){ var y = m.y+m.h/2, h = G.haut(m.x+m.w/2); if(y>h-0.004 || y<h-0.045) return; var t = chiffres(m.t[0]); if(!/^[\d\s:.,;\/hoO°]{3,13}$/.test(t)) return;
      var re = /(\d{1,2})\s*[:.,;\/h]\s*([03])[0oO°]/g, x; while((x = re.exec(t))){ var a = +x[1], q = x[2]==='3' ? 30 : 0; if((a===8 || a===12 || a===14 || a===18) && !vues[q][a]){ vues[q][a] = 1; n[q]++; } } });
    return r===30 && n[0]>=2 && n[0]>n[30] ? -30 : r===0 && n[30]>=2 && n[30]>n[0] ? 30 : 0;
  }

  function depuisMots(mots, opts){
    opts = opts || {}; mots = mots.filter(function(m){ return m && m.t && m.t.length; });
    var G = grille(mots), o = {horaire:[], recap:[]}, i;
    var plein = mots.map(function(m){ return m.t[0]; }).join('\n');
    /* identité */
    var id = /(?:majuscules?\)?|Nom et Pr[ée]nom[^:]*)\s*[:.]*\s*([A-Z][A-Z' \-]{4,40})/.exec(plein); if(id) o.nom = trim(id[1]);
    if(!G) return {fiche:fiche(o, opts), grille:false};
    /* classes déjà connues : récapitulatif de la page, tableaux de l'établissement */
    var connues = {}; (opts.classes||[]).forEach(function(c){ var k = compact(c); if(k.length>2) connues[k] = {classe:c, poids:0.25}; });
    /* cases */
    var cases = {};
    jugerGraphie((opts.tableau ? casesTableau(opts.tableau, {colonnes:G.C.map(function(c){ return c.a; }), droiteAGauche:G.jx>G.C[G.C.length-1].x}).map(function(x){ return x.t; }) : []).concat(mots.filter(function(m){ return m.y>G.y0; }).map(function(m){ return m.t[0]; })), opts.cycle);
    mots.forEach(function(m){
      var cx = m.x+m.w/2, y = G.dy(cx, m.y+m.h/2), j = Math.round((y-G.ligne(0))/G.dj), r = (y-G.ligne(j))/G.dj; if(j<0 || j>5 || y<G.y0+G.dj*0.45) return;
      var cols = G.C.filter(function(c){ var rec = Math.min(m.x+m.w, c.d)-Math.max(m.x, c.g); return rec>0.42*(c.d-c.g) || (rec>0 && cx>=c.g && cx<c.d); }); if(!cols.length) return;
      if(cols.length===1){ var b0 = cols[0], w0 = b0.d-b0.g, v = Math.abs(cx-b0.g)<0.2*w0 ? -1 : Math.abs(cx-b0.d)<0.2*w0 ? 1 : 0, ix = G.C.indexOf(b0)+v; if(v && m.w>0.45*w0 && G.C[ix] && Math.abs(G.C[ix].a-b0.a)===60) cols = v<0 ? [G.C[ix], b0] : [b0, G.C[ix]]; }
      var haute = m.h>G.dj*1.25;
      m.t.slice(0,3).forEach(function(t, rang){
        var L = morceaux(str(t)); if(!L.length) return; var ar = /[\u0621-\u064a]/.test(t); if(ar) L = L.slice().reverse();
        var n = L.length, k = cols.length;
        cols.forEach(function(c, ci){ var idx = n===1 ? 0 : n>=k ? Math.floor((ci+0.5)*n/k) : Math.min(n-1, Math.floor((ci+0.5)*n/k)); var q = j+'-'+c.a; (cases[q] = cases[q]||{j:j, a:c.a, L:[]}).L.push({t:L[idx], rang:rang, r:Math.abs(r), k:k, n:n, haute:haute}); });
      });
    });
    if(opts.tableau){ var TB = casesTableau(opts.tableau, {colonnes:G.C.map(function(c){ return c.a; }), droiteAGauche:G.jx>G.C[G.C.length-1].x}); TB.forEach(function(x){ var q = x.j+'-'+x.a; if(!cases[q] && vide(x.t)) return; (cases[q] = cases[q]||{j:x.j, a:x.a, L:[]}).L.push({t:x.t, rang:0, r:0, k:1, n:1, tab:true}); }); }
    function lireCases(){
      var S = [];
      for(var q in cases){ var v = {}, net = {}, nt = {}, nv = {}, tb = {}, tot = 0, enc = 0;
        cases[q].L.forEach(function(x){ var d = decoder(x.t, connues, opts.cycle); var brut = str(x.t).replace(/[^A-Za-z0-9\u0621-\u064a]/g,''); if(brut.length>=3) enc++; if(!d) return;
          var p = (x.rang ? 0.35 : 1)*(1/(0.5+d.c))*(d.marge>0.3 ? 1 : 0.6)*(x.haute ? 0.6 : 1)*(x.n<x.k ? 0.85 : 1); v[d.classe] = (v[d.classe]||0)+p; tot += p; if(x.tab) tb[d.classe] = 1; if(!x.rang && d.c+(connues[compact(d.classe)] ? connues[compact(d.classe)].poids : 0)<=0.45 && (d.classe==='Soutien' || compact(x.t).slice(-1)===d.classe.slice(-1))) net[d.classe] = (net[d.classe]||0)+1, x.tab ? (nt[d.classe] = 1) : (nv[d.classe] = 1); });
        var b = null, s = null; for(var c in v){ if(b===null || v[c]>v[b]){ s = b; b = c; } else if(s===null || v[c]>v[s]) s = c; }
        if(b===null){ if(enc) S.push({j:cases[q].j, a:cases[q].a, classe:'?', part:0, tot:0}); continue; }
        S.push({j:cases[q].j, a:cases[q].a, classe:b, part:v[b]/tot, tot:v[b], net:net[b]||0, deux:!!(nt[b] && nv[b]), tb:!!tb[b]});
      }
      return S;
    }
    /* récapitulatif : classes écrites au-dessus de la grille, avec leur nombre d'heures */
    mots.forEach(function(m){ var y = m.y+m.h/2; if(y>G.y0-0.12 || m.x>0.55) return; m.t.slice(0,2).forEach(function(t, rang){ morceaux(str(t)).forEach(function(p){ if(/^\d\/\d/.test(p) && opts.cycle==='qualifiant') return; var d = decoder(p, connues, opts.cycle); if(d && d.classe!=='Soutien' && d.c<1.3 && /\d$/.test(d.classe)){ var k = compact(d.classe); if(!connues[k]) connues[k] = {classe:d.classe, poids:rang ? 0.1 : 0.3}; else connues[k].poids = Math.min(0.6, connues[k].poids+0.12); } }); }); });
    var S = lireCases();
    /* seconde passe : les classes vues plusieurs fois dans la grille servent de référence aux cases mal lues */
    var freq = {}; S.forEach(function(x){ if(x.classe!=='?' && x.classe!=='Soutien') freq[x.classe] = (freq[x.classe]||0)+x.part; });
    for(var c in freq){ var kk = compact(c); if(freq[c]>=1.5) connues[kk] = {classe:c, poids:Math.min(0.9, (connues[kk] ? connues[kk].poids : 0)+0.1*freq[c])}; }
    S = lireCases();
    /* image filmée relue plusieurs fois : la même erreur répétée ne vaut pas confirmation */
    var nb = 2*Math.max(1, opts.lectures||1);
    var cnt = {}; S.forEach(function(x){ cnt[x.classe] = (cnt[x.classe]||0)+1; });
    S.forEach(function(x){ o.horaire.push({jour:JOURS[x.j], debut:hhmm(x.a), fin:hhmm(x.a+60), classe:x.classe==='?' ? 'Classe ?' : x.classe, sur:x.classe!=='?' && x.part>0.6 && (opts.tableau ? x.deux || (x.tb && x.net>=nb) : x.net>=nb) && (x.classe==='Soutien' || (/\d$/.test(x.classe) && cnt[x.classe]>=2))}); });
    var dec = decalage(mots, G); if(dec) o.horaire.forEach(function(x){ x.debut = hhmm(heure(x.debut)+dec); x.fin = hhmm(heure(x.fin)+dec); });
    var f = fiche(o, opts); f.source = 'hors ligne';
    if(dec) f.alertes.push('Heures corrigées à la main au-dessus de la grille : les séances sont comptées à partir de '+(dec<0 ? '8 h et 14 h' : '8 h 30 et 14 h 30')+'.');
    return {fiche:f, grille:true, colonnes:G.C.map(function(c){ return c.a; })};
  }

  /* Zones à recadrer et redresser avant la lecture en tableau : quatre coins (haut gauche, haut droit, bas droit, bas gauche). */
  function zones(mots){
    mots = mots.filter(function(m){ return m && m.t && m.t.length; });
    var G = grille(mots), r = {grille:null, recap:null};
    function b(v){ return Math.max(0, Math.min(1, v)); }
    if(G){ var n = G.C.length, rtl = G.jx>G.C[n-1].x, xg = b(rtl ? G.C[0].g-0.02 : G.jx-0.07), xd = b(rtl ? G.jx+0.07 : G.C[n-1].d+0.02), h = G.y0-0.017, f = G.ligne(5)+G.dj*0.62;
      r.grille = [[xg,b(G.retour(xg,h))],[xd,b(G.retour(xd,h))],[xd,b(G.retour(xd,f))],[xg,b(G.retour(xg,f))]];
      r.colonnes = G.C.map(function(c){ return c.a; }); r.droiteAGauche = rtl; r.decalage = decalage(mots, G);
      /* contour de chaque case, pour dessiner la lecture sur l'image */
      r.cases = []; for(var j=0;j<6;j++) G.C.forEach(function(c){ var u = G.ligne(j)-G.dj/2, v = G.ligne(j)+G.dj/2; r.cases.push({jour:JOURS[j], debut:hhmm(c.a+r.decalage), p:[[c.g,G.retour(c.g,u)],[c.d,G.retour(c.d,u)],[c.d,G.retour(c.d,v)],[c.g,G.retour(c.g,v)]]}); }); }
    /* récapitulatif : entre « القسم » et « عدد الساعات المنجزة » */
    var A = null, T = null, lim = G ? G.y0-0.08 : 0.6;
    mots.forEach(function(m){ var t = arabe(m.t[0]), y = m.y+m.h/2; if(y>lim) return; if(/^ال[قغف]سم$/.test(t) && (!A || y<A.y)) A = {x:m.x+m.w, y:m.y, h:m.h}; if(/المنجزه|التلاميد|التلاميذ|الاضافيه/.test(t) && (!T || y>T.y)) T = {y:m.y+m.h}; });
    if(A && T && T.y>A.y+0.03 && T.y<A.y+0.25){ var d = b(A.x+0.015); r.recap = [[0,b(A.y-0.012)],[d,b(A.y-0.012)],[d,b(T.y+0.012)],[0,b(T.y+0.012)]]; }
    return r;
  }
  /* Tableau rendu en HTML ou en Markdown par un moteur de lecture de tableaux → lignes de cases (cases fusionnées dépliées). */
  function lignesTableau(txt){
    txt = str(txt); var L = [], m;
    function net(c){ return trim(c.replace(/<br\s*\/?>/gi,' ').replace(/<[^>]+>/g,' ').replace(/&nbsp;/g,' ').replace(/&amp;/g,'&').replace(/\$|\\[a-z]+|[{}^_]/g,' ')); }
    if(/<tr/i.test(txt)){
      var att = [], R = txt.split(/<tr[^>]*>/i).slice(1);
      R.forEach(function(r){ var c = [], re = /<t[dh]([^>]*)>([\s\S]*?)(?=<t[dh]|<\/t[dh]>|<\/tr>|$)/gi, k = 0;
        function saute(){ while(att[k] && att[k].n>0){ att[k].n--; c.push(att[k].v); k++; } }
        while((m = re.exec(r))){ saute(); var cs = +((/colspan\D*(\d+)/i.exec(m[1])||[])[1]||1), rs = +((/rowspan\D*(\d+)/i.exec(m[1])||[])[1]||1), v = net(m[2]); for(var i=0;i<cs && i<12;i++){ c.push(v); if(rs>1) att[k] = {n:rs-1, v:v}; k++; } }
        saute(); L.push(c); });
      return L;
    }
    txt.split(/\n/).forEach(function(l){ if(l.indexOf('|')<0 || /^[\s|:\-]+$/.test(l)) return; L.push(l.replace(/^\s*\|/,'').replace(/\|\s*$/,'').split('|').map(net)); });
    return L;
  }
  function sansSalle(c){ /* « TCSF4 ق4 », « 1Bac SMF / S1 » → classe + salle */
    var s = trim(chiffres(c)), m = /^(.*?[A-Za-z\u0621-\u064a0-9].*?)[\s\/,;()\-]+((?:salle|s|قاعة|ق)\s*[.°:]?\s*\d{1,3}|\d{1,3}\s*ق|[A-Z]\s?\d{1,2})\)?$/i.exec(s);
    if(m && !/^(?:T\.?\s*C|[1-3]\s*(?:ERE?|EME|E)?\s*(?:BAC?|AC|ASC|APIC)?)\s*$/i.test(trim(m[1])) && !/^[123]\s*[\/\-]\s*\d{1,2}$/.test(s)) return [trim(m[1]), m[2].replace(/^(\d+)\s*ق$/,'ق$1')];
    return [s, ''];
  }
  /* Cases d'une grille lue en tableau : [{j, a, t}]. La mise en page (colonnes) fait foi sur l'en-tête lu. */
  function casesTableau(txt, q){
    var L = lignesTableau(txt), col = null, i, k, larg = 0, out = []; q = q || {};
    for(i=0;i<L.length && i<4;i++){ var H = L[i].map(function(c){ return plage(c); }), n = H.filter(Boolean).length; if(n>=4 && H.every(function(h){ return !h || h[0]>=420; })){ col = H; L = L.slice(i+1); break; } }
    L = L.filter(function(r){ return r.length>=3; }); L.forEach(function(r){ larg = Math.max(larg, r.length); });
    var C = q.colonnes; if(C && C.length && (larg===C.length+1 || larg===C.length || larg===C.length+2)){ var dec = q.droiteAGauche===false ? larg-C.length : 0; col = []; for(k=0;k<larg;k++) col.push(null); C.forEach(function(a, x){ if(x+dec<larg) col[x+dec] = [a, a+60]; }); }
    if(!col) return out;
    var js = L.map(function(r){ var j = -1; for(var z=r.length-1; z>=0 && j<0; z--) if(!col[z]) j = jour(r[z]); return j; }), pr = -1, ok = true;
    js.forEach(function(j){ if(j>=0){ if(j<=pr) ok = false; pr = j; } });
    if(!ok) js = js.map(function(){ return -1; });
    if(L.length===6 && js.every(function(j, x){ return j<0 || j===x; })) js = [0,1,2,3,4,5];
    else for(i=0;i<js.length;i++) if(js[i]<0){ if(i && js[i-1]>=0 && (js[i+1]===undefined || js[i+1]<0 || js[i+1]===js[i-1]+2)) js[i] = js[i-1]+1; else if(!i && js[1]===1) js[0] = 0; }
    L.forEach(function(r, y){ if(js[y]<0 || js[y]>5) return;
      for(var z=0;z<r.length;z++){ if(!col[z] || vide(r[z])) continue; var t = r[z], suiv = r[z+1];
        /* classe écrite sur deux colonnes et coupée par le trait : « 1BAC | SEF2 » */
        if(col[z+1] && !vide(suiv) && Math.abs(col[z+1][0]-col[z][0])===60 && /^\W*(?:\d{0,2}\s*ق?\s*(?=T))?(?:T\.?\s*C\.?(?:\s*[S$5][A-Z]{0,1})?|[123]?\s*(?:ERE?|EME)?\s*B\s*A?\s*C?(?:\s*S[A-Z]{0,2})?|[1-3]\s*(?:EME|ERE)?)\W*$/i.test(t) && !/^\W*(?:T\s*C|[1-3]\s*(?:B|A|EME)|sout)/i.test(suiv)){ t = (t+suiv).replace(/^\W*\d{0,2}\s*ق?\s*(?=T\s*C)/i,''); out.push({j:js[y], a:col[z][0], t:t}); out.push({j:js[y], a:col[z+1][0], t:t}); z++; continue; }
        out.push({j:js[y], a:col[z][0], t:t.replace(/^\W*(?:\d{1,2}\s*ق?|ق\s*\d{1,2})\s*(?=T\s*\.?\s*C|[12]\s*B)/i,'')}); } });
    return out;
  }
  function lireRecap(txt, opts){
    var R = lignesTableau(txt), rc = null, rh = null, out = [];
    R.forEach(function(r){ var cl = r.filter(function(c){ return /^(TC|[12]BAC|\dAC|\dAPIC)/.test(classe(sansSalle(c)[0], opts && opts.cycle)); }).length, nb = r.filter(function(c){ var x = nombre(c); return /^\D*\d{1,2}\D*$/.test(c) && x>=1 && x<=10; }).length;
      if(!rc && cl>=1) rc = r; else if(rc && !rh && nb>=Math.max(1,cl) && !r.some(function(c){ return /تلام|effectif/i.test(arabe(c)); })) rh = r; });
    if(rc) rc.forEach(function(c, z){ var v = classe(sansSalle(c)[0], opts && opts.cycle); if(!/^(TC|[12]BAC|\dAC|\dAPIC)/.test(v)) return; var hh = rh ? nombre(rh[z]) : 0; out.push({classe:v, heures:hh<=10 ? hh : 0}); });
    return out;
  }
  /* Grille lue en tableau, sans les positions des mots. */
  function depuisTableaux(q, opts){
    jugerGraphie(casesTableau(q.grille, q).map(function(x){ return x.t; }), opts && opts.cycle);
    var o = {horaire:[], recap:lireRecap(q.recap||'', opts)};
    casesTableau(q.grille, q).forEach(function(x){ var p = sansSalle(x.t), d = decoder(p[0], {}, opts && opts.cycle); o.horaire.push({jour:JOURS[x.j], debut:hhmm(x.a), fin:hhmm(x.a+60), classe:d ? d.classe : p[0], salle:p[1], sur:!!d && d.c<0.45}); });
    var mt = /المنجز[\u0629\u0647]\s*:?\D{0,6}(\d{1,2})/.exec(arabe(chiffres(q.recap||''))); if(mt) o.totalHeures = +mt[1];
    var f = fiche(o, opts); f.source = 'tableau'; return f;
  }
  /* Deux lectures de la même page (mots positionnés, tableau, IA) : l'accord confirme, le désaccord signale. */
  function fusionner(p, s2){
    function H(f){ var m = {}; f.horaire.forEach(function(x){ var j = jour(x.jour), a = heure(x.debut), b = heure(x.fin); for(;a<b;a+=60) m[j*10000+a] = {j:j, a:a, b:Math.min(b,a+60), classe:x.classe, salle:x.salle, sur:x.sur}; }); return m; }
    if(!p || !p.horaire.length) return s2; if(!s2 || !s2.horaire.length) return p;
    var A = H(p), B = H(s2), o = {horaire:[]}, k, ecart = 0, seuls = 0;
    for(k in A){ var x = A[k], y = B[k]; if(y){ var meme = cle(y.classe)===cle(x.classe) || proche(x.classe, y.classe); if(meme) x.sur = true; else if(y.sur && y.classe!=='Classe ?'){ x.sur = false; ecart++; } if(!x.salle) x.salle = y.salle; } o.horaire.push(x); }
    for(k in B) if(!A[k] && B[k].sur && !p.recoupe){ B[k].sur = false; seuls++; o.horaire.push(B[k]); }
    var f = fiche({nom:p.nom||s2.nom, nomAr:p.nomAr||s2.nomAr, ppr:p.ppr||s2.ppr, etablissement:p.etablissement||s2.etablissement, matiere:p.matiere||s2.matiere, recap:p.recap.length ? p.recap : s2.recap, totalHeures:p.total||s2.total,
      horaire:o.horaire.map(function(x){ return {jour:JOURS[x.j], debut:hhmm(x.a), fin:hhmm(x.b), classe:x.classe, salle:x.salle, sur:x.sur}; })});
    if(ecart) f.alertes.push(ecart+' case(s) lue(s) différemment par les deux moteurs.');
    if(seuls) f.alertes.push(seuls+' case(s) vue(s) par un seul des deux moteurs.');
    f.recoupe = f.recoupe && !ecart && !seuls; f.source = 'double lecture'; f.rotation = 0; return f;
  }

  /* Emploi du temps graphique : place de chaque séance (0…1) sur l'axe des heures, pause de midi resserrée. */
  function modele(horaire){
    var S = (horaire||[]).map(function(h, i){ return {i:i, j:jour(h.jour), a:heure(h.debut), b:heure(h.fin)}; }), ok = S.filter(function(x){ return x.j>=0 && x.a>=360 && x.b>x.a && x.b<=1320; });
    var a = 480, b = 720, c = 840, d = 1080, P = 18, t;
    function des(v){ return ok.some(function(x){ return x.a===v; }); }
    ok.forEach(function(x){ if(x.a<780){ a = Math.min(a, x.a); b = Math.max(b, Math.min(x.b, 810)); } else { c = Math.min(c, x.a); d = Math.max(d, x.b); } });
    if(des(510) && !des(480) && a===480){ a = 510; b = Math.max(b, 750); }
    if(c===840 && ok.some(function(x){ return x.a>=870 && x.a%60===30; }) && !ok.some(function(x){ return x.a>=840 && x.a%60===0; })){ c = 870; d = Math.max(d, 1110); }
    var T = b-a+d-c+P; function X(m){ return m<=b ? (m-a)/T : (b-a+P+Math.max(m,c)-c)/T; }
    var H = []; for(t=a;t<b;t+=60) H.push(t); for(t=c;t<d;t+=60) H.push(t);
    return {jours:JOURS, heures:H.map(function(m){ return {h:hhmm(m), fin:hhmm(m+60), x:X(m), w:X(Math.min(m+60, m<c ? b : d))-X(m)}; }),
      blocs:ok.map(function(x){ return {i:x.i, j:x.j, x:X(x.a), w:X(x.b)-X(x.a), conflit:ok.some(function(y){ return y.i!==x.i && y.j===x.j && y.a<x.b && y.b>x.a; })}; })};
  }

  function json(txt){
    var q = JSON.parse(txt), r = null;
    if(q.op==='prompt') r = {prompt:PROMPT};
    else if(q.op==='lire') r = {fiches:lire(q.texte, q.opts)};
    else if(q.op==='pages') r = {fiches:grouper((q.textes||[]).map(function(t, i){ var f = lire(t, q.opts)[0] || fiche({}, q.opts); f.pages = [i]; return f; }))};
    else if(q.op==='zones') r = zones(q.mots||[]);
    else if(q.op==='tableaux') r = {fiche:depuisTableaux(q, q.opts||{})};
    else if(q.op==='fusion') r = {fiche:fusionner(q.a, q.b)};
    else if(q.op==='mots') r = depuisMots(q.mots||[], q.opts);
    else if(q.op==='reconnaitre') r = {ens:reconnaitre(q.textes||[], q.ens||[], q.ctx)};
    else if(q.op==='assembler') r = {dossiers:assembler(q.pages||[])};
    else if(q.op==='fiche') r = {fiche:fiche(q.fiche||{}, q.opts)};
    else if(q.op==='rapprocher') r = {ens:rapprocher(q.fiche, q.ens||[], q.ctx)};
    else if(q.op==='plages') r = {plages:(q.textes||[]).map(function(t){ var s = chiffres(t).replace(/[oO]/g,'0'), m = /(\d{1,2})\D{0,2}([0-5]\d)\D{1,5}(\d{1,2})\D{0,2}([0-5]\d)/.exec(s), p = null; if(m){ p = [+m[1]*60+ +m[2], +m[3]*60+ +m[4]].sort(function(x,y){ return x-y; }); } else p = plage(t); return p && p[1]-p[0]===60 && p[0]>=420 && p[1]<=1200 ? p[0] : -1; })};
    else if(q.op==='modele') r = modele(q.horaire);
    else if(q.op==='enregistrer') r = {horaire:enregistrer(q.horaire, q.matiere)};
    return JSON.stringify(r);
  }
  return {VERSION:VERSION, PROMPT:PROMPT, A_VERIFIER:A_VERIFIER, lire:lire, grouper:grouper, rapprocher:rapprocher, reconnaitre:reconnaitre, assembler:assembler, enregistrer:enregistrer, classe:classe, extraire:extraire, depuisMots:depuisMots, zones:zones, depuisTableaux:depuisTableaux, fusionner:fusionner, modele:modele, json:json};
})();
if(typeof module!=='undefined' && module.exports) module.exports = ScanTS;
