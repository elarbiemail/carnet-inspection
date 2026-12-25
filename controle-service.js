/* Contrôle automatique des tableaux de service (جداول الحصص) — moteur unique des carnets web, Android, Mac et
   d'iNSPECTAPP. Critères : « دليل ضوابط إعداد جداول الحصص بالتعليم الثانوي الإعدادي والتأهيلي », juillet 2021
   (les numéros de page sont ceux imprimés dans le guide).
   Trois niveaux : « ecart » (règle non respectée), « doute » (à l'inspecteur de juger), « info » (n'empêche pas
   la validation). Seul un tableau sans écart ni doute est « conforme ». JavaScript ES5, sans dépendance. */
var ControleTS = (function(){
  var JOURS = ['lundi','mardi','mercredi','jeudi','vendredi','samedi','dimanche'];
  var JFR = ['lundi','mardi','mercredi','jeudi','vendredi','samedi','dimanche'];
  var JAR = ['الإثنين','الثلاثاء','الأربعاء','الخميس','الجمعة','السبت','الأحد'];
  var VERSION = 3;

  function plain(s){
    s = String(s===null||s===undefined ? '' : s);
    var from = 'àâäáãéèêëíìîïóòôöõúùûüçñÀÂÄÁÃÉÈÊËÍÌÎÏÓÒÔÖÕÚÙÛÜÇÑ', to = 'aaaaaeeeeiiiiooooouuuucnAAAAAEEEEIIIIOOOOOUUUUCN', o = '';
    for(var i=0;i<s.length;i++){ var k = from.indexOf(s.charAt(i)); o += k<0 ? s.charAt(i) : to.charAt(k); }
    return o;
  }
  function trim(s){ return String(s===null||s===undefined ? '' : s).replace(/^\s+|\s+$/g, ''); }
  function minutes(s){ var m = /^\s*(\d{1,2})\s*[h:.]?\s*(\d{2})?/i.exec(String(s||'')); return m && +m[1]<24 ? +m[1]*60+(+(m[2]||0)) : -1; }
  function hm(m){ var r = m%60; return Math.floor(m/60)+'h'+(r ? (r<10?'0':'')+r : ''); }
  function hmAr(m){ var r = m%60; return Math.floor(m/60)+':'+(r<10?'0':'')+r; }
  function hrs(m){ var h = Math.round(m/6)/10; return String(h).replace('.', ','); }
  function heuresAr(m){ var h = Math.round(m/6)/10; return h===1 ? 'ساعة واحدة' : h===2 ? 'ساعتان' : h>=3 && h<=10 ? hrs(m)+' ساعات' : hrs(m)+' ساعة'; }
  function list(a, sep){ return a.join(sep); }

  /* ---- Classe : niveau et filière ---- */
  function parseClasse(nom){
    var brut = trim(nom), s = plain(brut).toUpperCase(), o = {nom:brut, niveau:'', cycle:'', filiere:'', heures:0, sur:true, pionnier:false};
    if(!brut) return o;
    if(/SOUTIEN|REMEDIATION|ACCOMPAGN|ENCADREMENT|TARL|دعم|مواكبة/.test(s)){ o.niveau = 'soutien'; return o; }
    if(/VERIFIER|\?/.test(s)) o.sur = false;
    s = s.replace(/\(.*?\)/g,' ').replace(/(\d)\s*(ERE?|EME|E|ND|NDE)\s+/,'$1 ').replace(/ANNEE\s+/,'').replace(/TRONC\s*COMMUN/,'TC').replace(/BACCALAUREAT/,'BAC');
    s = s.replace(/[^A-Z0-9]+/g,'');
    var m = /^([123])(APIC|ASC|AC|COLLEGE|C)(?![A-Z])/.exec(s) || /^([123])(APIC|ASC|AC)/.exec(s);
    if(m){ o.niveau = m[1]+'AC'; o.cycle = 'college'; o.heures = 4; o.filiere = 'college'; o.pionnier = m[2]==='APIC'; return o; }
    var niv = /^TC/.test(s) ? 'TC' : (m = /^([12])BAC/.exec(s)) ? m[1]+'BAC' : (m = /^([12])B(?=[A-Z])/.exec(s)) ? m[1]+'BAC' : '';
    if(!niv) return o;
    o.niveau = niv; o.cycle = 'qualifiant';
    var r = s.replace(/^TCS?(?=INTERN)/,'').replace(/^TC|^[12]BAC|^[12]B/,'').replace(/\d+$/,'').replace(/[^A-Z]/g,'');
    var f = /INTERN|BIOF|FRANC/.test(r);
    function set(x, h){ o.filiere = x; o.heures = h; return o; }
    if(!r) return o;                                            /* filière non précisée */
    if(/^(BP|PRO|BACPRO)/.test(r)) return set('pro', niv==='TC' ? 4 : 0);
    if(/^(AA|ARTS)/.test(r)) return set('arts', 4);
    if(/^(O|ORIG|CH|CHAR|LA|LANGUEAR)/.test(r) && !/^LET/.test(r)) return set('originel', 4);
    if(/^(T|TECH|STE|STM|TI)$/.test(r) || /^TECHNO/.test(r)) return set('techno', 4);
    if(/^(SEG|SGC|SECO|ECO|SCECO|SCIENCESECO|SCIENCESGEST)/.test(r) || (niv==='2BAC' && r==='SE')) return set('economie', niv==='TC' ? 4 : 2);
    if(/^(L|SH|LET|SCIENCESHUM|SCHUM|HUM)/.test(r)){
      if(f || /F$/.test(r) && !/^LETTRES?$/.test(r)) return set('lettres_f', 8);
      if(niv==='TC') return set('lettres', 4);
      if(niv==='1BAC') return set('lettres', 5);
      return /^(SH|LSH|SCIENCESHUM|SCHUM|HUM)/.test(r) ? set('humaines', 4) : set('lettres', 5);
    }
    if(f && niv==='TC') return set('sciences_f', 6);
    if(/^(SM|SCIENCESMATH|SCMATH|MATH)/.test(r)) return set(f || /F$/.test(r) ? 'maths_f' : 'maths', f || /F$/.test(r) ? 6 : 4);
    if(/^(S|PC|SVT|SP|SA|SCIENCES?|SC|EXP|PHYS)/.test(r)) return set(f || /F$/.test(r) ? 'sciences_f' : 'sciences', f || /F$/.test(r) ? 6 : 4);
    return o;
  }
  var DOUBLES = {5:1, 6:1, 8:2};                                /* formules des pages 14 à 16 */
  var FIL_AR = {5:'حصتان متصلتان + 3 حصص منفصلة', 6:'حصتان متصلتان + 4 حصص منفصلة', 8:'حصتان متصلتان + حصتان متصلتان + 4 حصص منفصلة'};
  var FIL_FR = {5:'une séance de 2 h + 3 séances d\'1 h', 6:'une séance de 2 h + 4 séances d\'1 h', 8:'deux séances de 2 h + 4 séances d\'1 h'};

  /* ---- Créneaux ---- */
  function slots(horaire){
    var out = [], bad = 0;
    (horaire||[]).forEach(function(h){
      var j = -1, n = plain(h && h.jour).toLowerCase().replace(/[^a-z]/g,''), a = minutes(h && h.debut), b = minutes(h && h.fin);
      for(var i=0;i<7;i++) if(JOURS[i]===n) j = i;
      if(j<0 || a<0 || b<=a){ bad++; return; }
      /* « 1BAC SH1 (à vérifier) » : même classe que « 1BAC SH1 », avec une lecture à confirmer */
      var c0 = trim(h.classe), c = trim(c0.replace(/\s*\(?\s*[àa]\s+v[ée]rifier\s*\)?/ig,'')), v = c!==c0;
      out.push({j:j, a:a, b:b, c:c, v:v, k:plain(c).toUpperCase().replace(/[^A-Z0-9\u0600-\u06FF]+/g,'')});
    });
    out.sort(function(x,y){ return x.j-y.j || x.a-y.a; });
    out.bad = bad; return out;
  }
  function signature(horaire){
    var s = slots(horaire).map(function(x){ return x.j+'-'+x.a+'-'+x.b+'-'+x.k+(x.v ? '?' : ''); }).join('|'), h = 5381;
    for(var i=0;i<s.length;i++) h = ((h*33) ^ s.charCodeAt(i)) >>> 0;
    return VERSION+':'+h.toString(36);
  }

  /* ---- Contrôle d'un tableau ----
     e = {nom, ppr, telephone, email, matiere, statut, notes, horaire}, etab = {cycle, type},
     autres = [{nom, horaire}] : enseignant(e)s de la même matière dans l'établissement.
     opts.tolerance : au lycée, l'inspecteur admet une séance de 2 h de plus que la formule du guide (une pour les
     classes de 4 h, deux pour celles de 5 ou 6 h) ; le motif reste affiché, sans bloquer la validation. */
  function controler(e, etab, autres, opts){
    e = e || {}; etab = etab || {}; opts = opts || {};
    var M = [], S = slots(e.horaire);
    function add(g, code, page, fr, ar){ M.push({g:g, code:code, page:page, fr:fr, ar:ar||''}); }
    function fin(){
      var ec = M.filter(function(m){ return m.g==='ecart'; }).length, d = M.filter(function(m){ return m.g==='doute'; }).length;
      return {version:VERSION, verdict: ec ? 'ecart' : d ? 'doute' : 'conforme', volume: vol/60, soutien: sout/60, requis: req, motifs:M,
              observation: observation(M), signature: signature(e.horaire)};
    }
    var vol = 0, sout = 0, req = 0;
    S.forEach(function(x){ vol += x.b-x.a; });
    if(!S.length){ add('doute','absent',0,'Emploi du temps non saisi : contrôle impossible.'); return fin(); }
    if(S.bad) add('doute','illisible',0,S.bad+' séance(s) au jour ou à l\'horaire incomplet : saisie à vérifier.');

    /* matière : les formules détaillées programmées ici sont celles du français */
    var fr = /fran|الفرنسية/i.test(plain(e.matiere)+String(e.matiere||'')) || !trim(e.matiere);
    if(!fr) add('doute','matiere',12,'Matière « '+trim(e.matiere)+' » : seules les règles générales sont contrôlées, les formules propres à la matière restent à vérifier.');
    if(!trim(e.matiere)) add('doute','matiere_vide',10,'Matière non renseignée dans la fiche.');

    /* classes */
    var K = {}, ordre = [];
    S.forEach(function(x){ if(!K[x.k]){ K[x.k] = {info:parseClasse(x.c), s:[], min:0}; ordre.push(x.k); } K[x.k].s.push(x); K[x.k].min += x.b-x.a; if(x.v) K[x.k].v = (K[x.k].v||[]).concat([x]); });
    var classes = ordre.map(function(k){ return K[k]; }), ens = classes.filter(function(c){ return c.info.niveau!=='soutien'; });
    classes.forEach(function(c){ if(c.info.niveau==='soutien') sout += c.min; });
    ens.forEach(function(c){
      if(!c.info.nom) add('doute','classe_vide',10,'Séance(s) sans nom de classe ('+hrs(c.min)+' h).','عدم التنصيص على القسم في '+heuresAr(c.min)+' من جدول الحصص.');
      else if(!c.info.niveau) add('doute','classe_inconnue',10,'Classe « '+c.info.nom+' » : niveau non reconnu.','رمز القسم «'+c.info.nom+'» غير واضح؛ المرجو اعتماد الرموز الموحدة للمستويات والشعب.');
      else if(!c.info.sur) add('doute','classe_verifier',10,'Classe « '+c.info.nom+' » : nom à vérifier.');
      if(c.info.nom && c.v) add('doute','seance_verifier',10,'Classe « '+c.info.nom+' » : lecture à confirmer pour '+c.v.map(function(x){ return JFR[x.j]+' '+hm(x.a)+'-'+hm(x.b); }).join(', ')+'.');
    });

    /* cycle et volume réglementaire */
    var nc = ens.filter(function(c){ return c.info.cycle==='college'; }).length, nq = ens.filter(function(c){ return c.info.cycle==='qualifiant'; }).length;
    var cyc = nc && nq ? 'mixte' : nc ? 'college' : nq ? 'qualifiant' : /college_q/.test(etab.cycle||'') ? 'mixte' : etab.cycle==='college' ? 'college' : 'qualifiant';
    req = cyc==='college' ? 24 : 21;
    if(cyc==='mixte') add('doute','mixte',22,'Classes de collège et de lycée dans le même tableau : volume réglementaire (24 h ou 21 h) à déterminer.');
    else if(vol/60 < req-0.01) add('doute','incomplet',11,'Service incomplet : '+hrs(vol)+' h sur '+req+' h'+(sout ? '' : ', sans séance de soutien inscrite')+'.',
      'الغلاف الزمني الأسبوعي غير مكتمل ('+hrs(vol)+' ساعة عوض '+req+')؛ يتعين استكماله بترسيم حصص الدعم أو المواكبة التربوية في جدول الحصص.');
    else if(vol/60 > req+0.01) add('doute','depassement',11,'Volume de '+hrs(vol)+' h, au-delà des '+req+' h réglementaires : heures supplémentaires à confirmer.',
      'الغلاف الزمني الأسبوعي ('+hrs(vol)+' ساعة) يتجاوز '+req+' ساعة؛ المرجو توضيح وضعية الساعات الإضافية.');
    if(sout > 240) add('doute','soutien',11,'Soutien ou accompagnement : '+hrs(sout)+' h (maximum de 4 h pour l\'accompagnement).','عدد ساعات المواكبة ('+hrs(sout)+') يتجاوز أربع ساعات في الأسبوع.');
    if(!ens.length) add('doute','sans_classe',21,'Tableau composé uniquement de soutien.','جدول الحصص مخصص للدعم فقط دون إسناد أقسام.');

    /* niveaux */
    var niv = {}, nn = 0; ens.forEach(function(c){ if(c.info.niveau && !niv[c.info.niveau]){ niv[c.info.niveau] = 1; nn++; } });
    if(nn===1 && ens.length>1) add('doute','un_niveau',10,'Un seul niveau attribué ; le guide en demande au moins deux.','إسناد مستوى دراسي واحد فقط؛ ينبغي إسناد مستويين دراسيين على الأقل.');

    /* chevauchements et journées */
    var jours = {}, parJour = [], d;
    for(var i=0;i<S.length;i++) for(var q=i+1;q<S.length;q++) if(S[i].j===S[q].j && S[q].a<S[i].b)
      add('ecart','chevauchement',10,'Deux séances se chevauchent le '+JFR[S[i].j]+' à '+hm(S[q].a)+' ('+(S[i].c||'?')+' et '+(S[q].c||'?')+').','تداخل حصتين يوم '+JAR[S[i].j]+' على الساعة '+hmAr(S[q].a)+' ('+S[i].c+' / '+S[q].c+').');
    S.forEach(function(x){ jours[x.j] = (jours[x.j]||0)+x.b-x.a; });
    for(d=0; d<7; d++) if(jours[d]){
      parJour.push(d);
      if(jours[d] > 360) add(nq ? 'ecart' : 'doute','jour6',10,hrs(jours[d])+' h de cours le '+JFR[d]+' (maximum de 6 h par jour'+(nq ? '' : ', énoncé pour le lycée')+').','تجاوز ست ساعات عمل يوم '+JAR[d]+' ('+heuresAr(jours[d])+').');
      else if(jours[d]===360 && nq){
        var am = 0, pm = 0; S.forEach(function(x){ if(x.j===d){ if(x.a<780) am = 1; else pm = 1; } });
        if(!(am && pm)) add('doute','jour6bloc',10,'6 h le '+JFR[d]+' sur une seule demi-journée.','برمجة ست ساعات يوم '+JAR[d]+' في فترة واحدة دون فصل بين الصباح والمساء.');
      }
    }
    if(vol >= 900 && parJour.length <= 3) add('doute','concentre',10,'Service concentré sur '+parJour.length+' jours.','عدم التوازن في توزيع الحصص على أيام الأسبوع (تجميعها في '+parJour.length+' أيام).');

    /* règles du français, classe par classe */
    if(fr) ens.forEach(function(c){
      var I = c.info, n = I.nom; if(!n || !I.niveau) return;
      var J = {}, days = [], H = Math.round(c.min/6)/10;
      c.s.forEach(function(x){ (J[x.j] = J[x.j] || []).push(x); }); for(var z=0;z<7;z++) if(J[z]) days.push(z);
      var dbl = [], split = [], big = [];
      days.forEach(function(z){
        var t = 0, colle = false; J[z].forEach(function(x, i){ t += x.b-x.a; if(x.b-x.a>=120 || (i && x.a-J[z][i-1].b<=20)) colle = true; });
        if(t>120) big.push(z); else if(t>60){ if(colle) dbl.push(z); else split.push(z); }
      });
      var g = I.pionnier ? 'doute' : 'ecart', pio = I.pionnier ? ' (collège pionnier : organisation propre possible)' : '';
      var ref = I.heures;
      if(!ref) add('doute','filiere',15,n+' : filière non précisée, volume de référence inconnu ('+H+' h saisies).','القسم '+n+': الشعبة أو المسلك غير محدد؛ المرجو توضيحه.');
      else if(Math.abs(H-ref) > 0.01) add('doute','volume_classe',I.cycle==='college' || I.niveau==='TC' ? 14 : 15, n+' : '+hrs(c.min)+' h par semaine au lieu de '+ref+' h.','القسم '+n+': الغلاف الزمني الأسبوعي '+heuresAr(c.min)+' عوض '+heuresAr(ref*60)+'.');
      var eff = ref || H, max = DOUBLES[eff]||0;
      big.forEach(function(z){ add(g,'jour_classe',14,n+' : plus de deux heures le '+JFR[z]+pio+'.','القسم '+n+': برمجة أكثر من ساعتين يوم '+JAR[z]+'.'); });
      if(dbl.length > max){
        var jf = dbl.map(function(z){ return JFR[z]; }).join(', '), ja = dbl.map(function(z){ return JAR[z]; }).join(' و');
        var tol = opts.tolerance && I.cycle==='qualifiant' && eff>=4 && dbl.length===max+1;
        if(eff <= 4) add(tol ? 'info' : ref ? g : 'doute','deux_heures',14,n+' : deux heures consécutives le '+jf+' ('+eff+' h par semaine : une seule heure par jour)'+pio+'.','القسم '+n+': برمجة ساعتين متتاليتين يوم '+ja+'، في حين ينبغي الاقتصار على ساعة واحدة في اليوم.');
        else add(tol ? 'info' : eff<6 && ref ? 'ecart' : 'doute','formule',15,n+' : '+dbl.length+' séances de 2 h ('+jf+') ; formule du guide : '+(FIL_FR[eff]||'séances séparées')+'.','القسم '+n+': '+(dbl.length===2 ? 'برمجة حصتين مزدوجتين' : 'برمجة '+dbl.length+' حصص مزدوجة')+' (يوم '+ja+')؛ الصيغة المعتمدة: '+(FIL_AR[eff]||'حصص منفصلة')+'.');
      }
      split.forEach(function(z){ add('doute','deux_seances',14,n+' : deux séances séparées le '+JFR[z]+' (une seule séance par jour prévue).','القسم '+n+': برمجة حصتين منفصلتين في نفس اليوم ('+JAR[z]+')، والمطلوب حصة واحدة في اليوم.'); });
      if(eff===2 && days.length===2 && days[1]-days[0]===1) add('doute','rapproche',15,n+' : les deux séances sont sur deux jours qui se suivent.','القسم '+n+': الحصتان مبرمجتان في يومين متتاليين؛ ينبغي المباعدة بينهما.');
      if(eff>=3 && days.length>=2 && (days[days.length-1]<=2 || days[0]>=3)) add('doute','groupe',10,n+' : séances regroupées en '+(days[0]>=3 ? 'fin' : 'début')+' de semaine.','القسم '+n+': تجميع الحصص في '+(days[0]>=3 ? 'نهاية' : 'بداية')+' الأسبوع.');
      /* recommandations « autant que possible » ; en français, l'examen a lieu en 3e année du collège et en
         1re année du baccalauréat (pas en 2e année) */
      if(I.niveau==='3AC' || I.niveau==='1BAC'){
        var tard = c.s.filter(function(x){ return x.b>960; }).length;
        if(tard) add(tard>1 ? 'doute' : 'info','apres16',10,n+' : '+tard+' séance(s) de classe à examen après 16 h.','القسم '+n+' (قسم إشهادي): برمجة '+(tard===1 ? 'حصة' : tard===2 ? 'حصتين' : tard+' حصص')+' بعد الرابعة مساء.');
      }
      if(c.s.length>=3){
        var ap = c.s.filter(function(x){ return x.a>=780; }).length;
        if(ap===c.s.length) add('doute','apresmidi',14,n+' : toutes les séances sont l\'après-midi.','القسم '+n+': جميع الحصص مبرمجة في الفترة المسائية؛ ينبغي مراعاة التوازن بين الصباح والمساء.');
        else if(!ap) add('info','matin',14,n+' : toutes les séances sont le matin.');
      }
    });

    /* même classe confiée à deux enseignant(e)s de la matière */
    (autres||[]).forEach(function(o){
      var vus = {}; slots(o.horaire).forEach(function(x){ var c = K[x.k]; if(c && x.k && c.info.niveau && c.info.niveau!=='soutien' && !vus[x.k]){ vus[x.k] = 1;
        add('doute','partagee',10,c.info.nom+' : classe également attribuée à '+o.nom+'.','القسم '+c.info.nom+': مسند أيضا إلى '+o.nom+'؛ المرجو التوضيح.'); } });
    });

    /* fiche personnelle */
    if(!trim(e.ppr)) add('doute','ppr',10,'PPR absent de la fiche.','رقم التأجير غير مثبت في الورقة الشخصية.');
    if(!trim(e.telephone) || !trim(e.email)) add('info','contact',10,(!trim(e.telephone) && !trim(e.email) ? 'Téléphone et adresse électronique absents' : !trim(e.telephone) ? 'Téléphone absent' : 'Adresse électronique absente')+' de la fiche.');
    if(etab.type==='prive') add('doute','prive',11,'Établissement privé : diplômes ou autorisation à joindre au tableau.','مؤسسة خصوصية: المرجو إرفاق الجدول ببطاقة المعلومات والشواهد أو الترخيص.');
    if(/illisible|a verifier|absent(e)? de la (fiche|photo)|a completer|lecture incertaine/i.test(plain(e.notes))) add('doute','notes',10,'Les notes de la fiche signalent une donnée à vérifier.');
    return fin();
  }
  /* Remarques en arabe du bordereau d'envoi : écarts d'abord, puis points à clarifier. */
  function observation(M){
    var t = []; ['ecart','doute'].forEach(function(g){ (M||[]).forEach(function(m){ if(m.g===g && m.ar && t.indexOf(m.ar)<0) t.push(m.ar); }); });
    return t.length>1 ? t.map(function(x){ return '- '+x; }).join('\n') : t.join('');
  }
  /* Remarques usuelles (liste française des carnets) → arabe du bordereau. */
  var USUELLES = {
    "Volume horaire hebdomadaire de l'enseignant(e) incomplet (masse horaire non respectée)":'الغلاف الزمني الأسبوعي للأستاذ(ة) غير مكتمل؛ يتعين استكماله بحصص الدعم أو المواكبة التربوية.',
    "Cours d'une même matière non répartis de façon équilibrée sur la semaine (concentrés en début ou fin de semaine)":'عدم توزيع حصص المادة بشكل متوازن خلال الأسبوع (تجميعها في بدايته أو نهايته).',
    "Séances non suffisamment espacées entre elles au cours de la semaine":'عدم المباعدة الكافية بين الحصص خلال الأسبوع.',
    "Séances d'une classe à examen programmées après 16h":'برمجة حصص قسم إشهادي بعد الرابعة مساء.',
    "Heures d'encadrement (soutien/accompagnement) du professeur(e) principal(e) dépassant 4h par semaine":'تجاوز ساعات المواكبة المسندة للأستاذ(ة) الرئيس(ة) أربع ساعات في الأسبوع.',
    "Professeur(e) stagiaire chargé(e) d'une classe à examen":'تكليف أستاذ(ة) متدرب(ة) بقسم إشهادي.',
    "Plus de six heures de cours programmées en une seule journée pour l'enseignant(e) (secondaire qualifiant)":'تجاوز ست ساعات عمل في اليوم الواحد بالسلك الثانوي التأهيلي.',
    "Non-respect de l'ordre de succession des composantes de la matière (Lecture, Langue, Oral, Écrit)":'عدم التنصيص على التسلسل المرجعي لمكونات المادة (Lecture، Langue، Oral، Écrit).',
    "Deux heures consécutives programmées en une seule séance pour une classe dont le volume hebdomadaire ne dépasse pas quatre heures":'برمجة ساعتين متتاليتين في حصة واحدة لقسم لا يتجاوز غلافه الأسبوعي أربع ساعات.',
    "Séances de la matière non espacées convenablement durant la semaine":'عدم احترام تباعد حصص المادة خلال الأسبوع.',
    "Volume horaire hebdomadaire non conforme au barème réglementaire du niveau/de la filière":'الغلاف الزمني الأسبوعي غير مطابق للحصيص المقرر للمستوى أو الشعبة.'
  };
  function arabe(txt){
    var s = String(txt||''); for(var k in USUELLES) if(USUELLES.hasOwnProperty(k)) s = s.split(k).join(USUELLES[k]);
    return s.replace(/;\s*(?=[\u0600-\u06FF])/g, '\n');
  }
  /* Reste-t-il du français dans une remarque destinée au bordereau arabe ? */
  function resteFrancais(txt){ return /[a-zà-ÿ]{4,}(\s+[a-zà-ÿ']{2,}){2,}/i.test(String(txt||'').replace(/Lecture|Langue|Oral|Écrit/g,'')); }

  /* Points du guide que l'application ne peut pas voir. */
  var PAPIER = ['En-tête officiel et imprimé unifié de la fiche personnelle (p. 10)', 'Cinq exemplaires originaux signés et cachetés (p. 10)', 'Dernière note d\'inspection et sa date (p. 10)', 'Composantes inscrites dans l\'ordre : Lecture, Langue, Oral, Écrit (p. 13-14)'];

  /* Applique un contrôle à une feuille {statut, observation, controle, auto}. La décision de l'inspecteur
     n'est jamais modifiée ; seule une validation posée par l'application peut être retirée. */
  function appliquer(f, r, date){
    var st = f.statut || 'en_attente', auto = f.auto===true || f.auto==='true';
    f.controle = {verdict:r.verdict, volume:r.volume, requis:r.requis, motifs:r.motifs, signature:r.signature, date:date||''};
    if(st==='en_attente' || auto){
      if(r.verdict==='conforme'){ f.statut = 'validee'; f.auto = true; }
      else { f.statut = 'en_attente'; f.auto = false; }
    }
    return f;
  }
  /* Décision de l'inspecteur : en cas de refus, les remarques en arabe sont proposées si le champ est vide. */
  function decider(f, statut){
    f.statut = statut; f.auto = false;
    if(statut==='non_validee' && !trim(f.observation) && f.controle) f.observation = observation(f.controle.motifs);
    return f;
  }
  /* Entrée unique en JSON pour les moteurs embarqués (Mac, Android, iNSPECTAPP). */
  function json(txt){
    var q = JSON.parse(txt), r;
    if(q.op==='controler'){ r = appliquer(q.feuille||{}, controler(q.enseignant, q.etablissement, q.autres, {tolerance:!!q.tolerance}), q.date); }
    else if(q.op==='decider') r = decider(q.feuille||{}, q.statut);
    else if(q.op==='signature') r = signature(q.horaire);
    else if(q.op==='arabe') r = {texte:arabe(q.texte), francais:resteFrancais(arabe(q.texte))};
    else r = null;
    return JSON.stringify(r);
  }
  return {VERSION:VERSION, PAPIER:PAPIER, controler:controler, appliquer:appliquer, decider:decider, observation:observation, signature:signature, arabe:arabe, resteFrancais:resteFrancais, parseClasse:parseClasse, json:json};
})();
