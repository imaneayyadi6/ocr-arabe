# ocr-service

Service autonome qui lit une CIN marocaine à partir d'une photo ou d'un scan :

- **recto** : numéro de CIN, nom et prénom en français, et nom et prénom en arabe (modèles PaddleOCR, voir plus bas) ;
- **verso** : zone MRZ (numéro de CIN, nom, prénom, avec contrôle des chiffres de vérification).

Aucune image n'est conservée, et ni CIN ni nom n'apparaissent dans les logs. Le résultat est toujours à relire par une personne.

## Prérequis

- **JDK 25** et **Maven 3.9.x**
- **Tesseract 5** avec le fichier `eng.traineddata` :
  - Windows : installeur UB Mannheim (5.4.0), dossier par défaut `C:\Program Files\Tesseract-OCR` ;
  - Linux : `sudo apt install tesseract-ocr` (`eng.traineddata` est inclus), puis indiquer son dossier
    dans `OCR_TESSDATA` (par exemple `/usr/share/tesseract-ocr/5/tessdata`) : le défaut est le chemin Windows.
- Les **modèles PaddleOCR** (format ONNX), fournis dans le dossier `models/` :

  | Fichier | Rôle | SHA-256 |
  |---|---|---|
  | `det.onnx` | Détection des zones de texte | `4D97C44A20D30A81AAD087D6A396B08F786C4635742AFC391F6621F5C6AE78AE` |
  | `rec_latin.onnx` | Reconnaissance du texte latin | `B20BD37C168A570F583AFBC8CD7925603890EFBCDC000A59E22C269D160B5F5A` |
  | `rec_arabic.onnx` | Reconnaissance du texte arabe (`inference.onnx` de https://huggingface.co/PaddlePaddle/arabic_PP-OCRv5_mobile_rec_onnx) | `799113EBF267FBE742DEB99EB36E8D42C9DDC5291CEACF92ADD41B4D52A59110` |
  | `rec_arabic.yml` | Liste des caractères arabes (`inference.yml` du même dépôt) | |

  Vérification sous Windows : `Get-FileHash models\*.onnx`

Tout tourne **en Java, sur processeur** (ONNX Runtime et Tess4J sont des dépendances Maven) : aucun
programme à lancer à côté, pas de GPU nécessaire.

## Lecture du recto

1. le détecteur PaddleOCR (`det.onnx`) trouve chaque ligne de texte ;
2. le modèle latin (`rec_latin.onnx`) lit les lignes ; les règles de mise en page retrouvent la CIN (en bas
   à gauche, ou sous la photo à droite sur l'ancien modèle), le prénom (1re ligne) et le nom (2e ligne),
   alignés sur « Né(e) le » ;
3. le modèle arabe (`rec_arabic.onnx`) lit les lignes de la colonne de droite (champs `nomArabe` et `prenomArabe`).

**Contrôle des noms en arabe :** un nom arabe n'est renvoyé **que s'il s'écrit comme le nom en français de la
carte, lettre par lettre** : خ = KH, ش = CH, ك = K, C ou G, ي = I, Y ou E, و = OU, O ou U, l'article ال = EL, E,
L ou rien (`الوزاني` = `OUAZZANI`, `العمراني` = `LAMRANI`) ; les voyelles courtes françaises peuvent être
sautées. `كديجة` est refusé pour `KHADIJA`, `ابوب` pour `AYOUB`. Chaque nom arabe va dans le champ du nom
français auquel il correspond (jamais selon l'ordre des lignes). Si le détecteur n'a pas trouvé la ligne arabe
(photo floue, penchée) ou l'a coupée, la bande où elle est imprimée, à côté du nom français, est relue. Si rien
ne correspond, le champ est **vide** et l'alerte « Nom ou prenom en arabe non confirme : saisissez-le
manuellement » est renvoyée. Les alertes ne contiennent jamais de nom.

**Correction avec la liste des noms connus** (`src/main/resources/noms-connus/prenoms.txt` et `noms.txt`, environ
950 prénoms et noms marocains courants, un par ligne ; une partie vient de Wikidata, licence CC0, noms portés par au moins 2 Marocains ou 4 Maghrébins). Une lecture arabe qui diffère d'**une lettre** (point,
hamza, ى, lettre sautée) d'un nom de la liste qui se prononce comme le nom français est remplacée par ce nom
(`سناع` -> `سناء`, `هذي` -> `هدى`, `يمان` -> `إيمان`), et le client est prévenu par une alerte (« corrige avec la liste des noms connus : comparez-le a la carte »). On part toujours de ce qui
est lu sur l'image : sans lecture, rien n'est inventé ; un nom de la liste n'est pas touché ; un nom rare absent
de la liste reste tel que lu ; une lettre lue n'est jamais effacée ; deux noms aussi proches : pas de
correction. Pour couvrir plus de noms, ajoutez-les aux fichiers (une ligne chacun, écrits comme sur la CIN).

**Choix par score parmi les noms possibles.** Le modèle arabe donne, pour chaque position de la ligne, la
probabilité de chaque lettre ; la lecture ordinaire ne garde que la plus probable. Pour un nom français donné
(`IMANE`), les noms de la liste qui se prononcent pareil (`إيمان`, `أيمن`…) sont notés sur ces probabilités, et
le plus probable est pris : si le modèle hésitait entre `ا` et `إ`, ou sur un point, la bonne écriture l'emporte
même quand la lecture a donné l'autre. Garde-fous : un nom n'est pris que s'il est assez probable sur l'image ;
deux noms presque aussi probables (`نبيل` / `نبيلة`) : pas de choix ; une lettre bien lue n'est jamais effacée
(`الحدادي` ne devient pas `الحداد`) ; un nom rare absent de la liste, nettement mieux vu, est gardé.

**Ligne arabe non trouvée :** la bande à côté du nom français est relue à plusieurs hauteurs (sur l'ancien
modèle, le nom arabe est imprimé plus haut) et s'arrête avant la photo ; si un nom manque encore, la colonne de
droite est agrandie deux fois et les lignes y sont cherchées de nouveau.

**Test sur 8 photos de CIN** (nouveau et ancien modèle, photos de téléphone, captures, scans ; images gardées
en local, jamais commitées) : CIN 8/8 ; prénom et nom en français 7/8 ; prénom arabe 6/8, nom arabe 5/8 ; les
champs arabes manquants (3) sont **vides avec alerte** (ligne non détectée ou mal lue), **aucun nom arabe faux**.
Environ **1 seconde par carte** sur processeur. La carte restante est un spécimen qui imprime le nom au-dessus du
prénom : nom et prénom y sont inversés, en français comme en arabe (la règle « prénom = 1re ligne » est celle
des vraies cartes).

**Test sur 60 cartes fictives** (20 cartes, chacune nette, grise et floue, et photographiée penchée) : prénom
arabe exact 60/60, nom arabe exact 57/60 (3 avec un espace en trop dans le nom, par ex. `بو هلال`), **aucun nom
arabe faux**, environ 1 seconde par carte. Avant le choix par score : 56/60 et 55/60, 6 champs vides.

**Limites connues :** l'orthographe exacte (hamza, ى) est à vérifier par l'agent ; une ligne arabe que le
détecteur ne voit pas (petite police de l'ancien modèle, photo floue) donne un champ vide.

**Temps maximum :** la lecture du recto s'arrête au bout de `OCR_BUDGET_MS` (6 s par défaut). La première lecture en
français est toujours terminée ; les relectures et les noms en arabe qui restent sont abandonnés, et ce qui a été lu est
renvoyé avec l'alerte « Temps de lecture depasse ». Avec `/cin/auto`, si le recto puis le verso sont lus, chacun a son budget.

**Tesseract en secours :** si les modèles ONNX sont absents, illisibles, ou tombent en panne pendant une lecture, le recto est
lu par Tesseract : CIN, nom et prénom en français seulement, moins bien, avec l'alerte « Lecture de secours (Tesseract) ».

## Lancer en local

Depuis la racine du projet (le dossier qui contient `pom.xml` et `models/`) :

```
mvn spring-boot:run
```

Dans un IDE, lancer `OcrServiceApplication` avec la racine du projet comme dossier de travail, sinon `./models` ne sera pas trouvé.

Le service écoute sur le port **8087**. Au démarrage, ces trois lignes doivent apparaître :

```
Moteur OCR pret : tessdata=..., langue=eng
Moteur PaddleOCR pret : ...
Modele arabe PaddleOCR pret : controle croise des noms en arabe actif
```

> **Attention :** si les modèles PaddleOCR ne sont pas trouvés, le service démarre quand même et lit le recto avec Tesseract, **sans erreur** (une alerte le signale dans chaque réponse), et beaucoup moins bien. Avant toute mesure, vérifiez que la ligne `Moteur PaddleOCR pret` est bien présente.
>
> De même, sans la ligne `Modele arabe PaddleOCR pret`, le recto est lu **sans noms arabes et sans erreur** : vérifiez que `models/rec_arabic.onnx` et `models/rec_arabic.yml` sont présents.

## Endpoints

Tous les endpoints reçoivent un fichier en `multipart/form-data`, dans le champ **`fichier`**. Formats acceptés : JPEG, PNG, BMP, TIFF, WEBP ou PDF (1re page), 10 Mo maximum.

| Méthode | Chemin | Rôle |
|---|---|---|
| POST | `/cin/recto` | Lit le recto : CIN, nom et prénom en français, nom et prénom en arabe |
| POST | `/cin` | Lit la MRZ du verso (pas d'arabe : la MRZ n'en contient pas) |
| POST | `/cin/auto` | Reconnaît la face envoyée puis la lit comme `/cin/recto` ou `/cin` |
| POST | `/documents/extraction` | Trouve un téléphone, un code-barres, un IBAN ou toute référence dans un document (voir plus bas) |

Documentation interactive : http://localhost:8087/swagger-ui.html

Exemple :

```
curl -F "fichier=@carte-fictive.png" http://localhost:8087/cin/auto
```

Réponse (données fictives) :

```json
{
  "face": "recto",
  "cin": "AB123456",
  "nom": "EL IDRISSI",
  "prenom": "MOHAMED",
  "nomArabe": "الإدريسي",
  "prenomArabe": "محمد",
  "statut": "A_VERIFIER",
  "alertes": ["Lecture du recto : relisez tous les champs (aucun chiffre de controle au recto)"],
  "dureeMs": 1200
}
```

`statut` vaut `CIN_CONFIRMEE` (verso, MRZ contrôlée), `A_VERIFIER` (au moins un champ lu) ou `ILLISIBLE`.

Les erreurs sont renvoyées au format ProblemDetail (RFC 9457) : 400 (requête invalide), 413 (fichier trop lourd), 422 (fichier non lisible), 503 (moteur indisponible ou service occupé).

## Extraction de références dans un document

`POST /documents/extraction` cherche des valeurs précises dans un document. Formats : PDF (texte ou scan), Word, Excel,
PowerPoint, OpenOffice, EPUB, RTF, HTML, CSV, texte et images. Le format est reconnu par le contenu, pas par l'extension.

| Paramètre | Rôle |
|---|---|
| `fichier` | Le document, 10 Mo maximum |
| `types` (répétable) | `TELEPHONE`, `EMAIL`, `CODE_BARRES`, `IBAN`, `RIB`, `ICE`, `CIN`, `DATE`, `MONTANT` |
| `champs` (répétable) | Étiquette dont on veut la valeur, telle qu'écrite dans le document : `N° facture`, `Référence` |

Sans `types` ni `champs`, tout ce qui est reconnu est renvoyé.

```
curl -F "fichier=@facture.pdf" -F "types=TELEPHONE" -F "types=CODE_BARRES" -F "champs=Référence" http://localhost:8087/documents/extraction
```

Chaque valeur a sa page, sa `source` (`TEXTE` : exact, `OCR` : à relire, `CODE_BARRES`) et sa `fiabilite` : `VERIFIE` (clé de
contrôle juste), `A_CONFIRMER` ou `CLE_INVALIDE`. Ce qui n'a pas été trouvé est dans `nonTrouves`.

**Limites :**

- 20 premières pages d'un PDF ;
- pages scannées : le texte arabe n'est pas lu, et l'OCR supprime souvent les espaces (`MohamedExemple`) ;
- PDF et documents contenant déjà du texte : le texte présent dans une petite image (logo) n'est pas lu ;
- un `CIN` n'est renvoyé que si le mot CIN (ou « carte nationale ») est sur la même ligne ou la précédente ;
- un petit code-barres sur un scan de basse résolution (vers 110 dpi) peut être manqué.

## Configuration

| Variable | Défaut | Rôle |
|---|---|---|
| `OCR_TESSDATA` | `C:/Program Files/Tesseract-OCR/tessdata` | Dossier de `eng.traineddata` |
| `OCR_PADDLE_DOSSIER` | `./models` | Dossier des modèles ONNX |
| `OCR_PADDLE_COTEMAX` | `960` | Plus grand côté de l'image donnée à la détection |
| `OCR_LANGUE` | `eng` | Langue Tesseract |
| `OCR_BUDGET_MS` | `6000` | Temps maximum de lecture d'une face, recto ou verso |
| `OCR_LECTURES_SIMULTANEES` | `4` | Lectures en parallèle avant de répondre 503 |
| `OCR_MAX_FILE_SIZE` | `10MB` | Taille maximum du fichier |
| `SERVER_PORT` | `8087` | Port HTTP |

## Tests

```
mvn clean package
```

Les tests utilisent uniquement des images générées et des données fictives. Les tests qui ont besoin de Tesseract ou des modèles PaddleOCR sont ignorés si ceux-ci ne sont pas installés (`OCR_TESSDATA`, `OCR_PADDLE_DOSSIER`).

## Benchmark

Mesure la précision et le temps de lecture sur 26 cartes fictives, chacune nette, grise et floue, et photographiée penchée
(environ 5 minutes) :

```
mvn test -Dtest=BenchmarkCinTest -Dbenchmark=true
```

Sous PowerShell, mettre les options entre guillemets : `mvn test "-Dtest=BenchmarkCinTest" "-Dbenchmark=true"`. Une seule
partie : ajouter `-Dbenchmark.partie=recto` (ou `secours`, `verso`). Résultats dans `target/benchmark` : `rapport.md` et
`lectures.csv`. Les cartes sont dessinées par le test, aucune image n'est à fournir. Le benchmark est ignoré par `mvn package`.

Résultats (PC portable, 12 processeurs logiques, 78 lectures par ligne de moteur) :

| | CIN exacte | Prénom / nom français | Noms arabes de la liste | Noms arabes hors liste | Temps moyen / max |
|---|---|---|---|---|---|
| Recto, ONNX | 77/78 | 78/78 et 78/78 | 114/114 | 30/42 (7 vides, 4 faux, 1 espace) | 1,4 s / 3,8 s |
| Recto, secours Tesseract | 45/78 (33 vides) | 32/78 et 32/78 (1 faux chacun) | non lus | non lus | 0,7 s / 2,2 s |
| Verso, MRZ | 48/78 (4 fausses) | 47/78 et 50/78 | | | 2,0 s / 6,0 s |

Un nom français à un espace près (`ELAMRI`) est compté juste. Les cartes sont dessinées avec les polices de Windows : ces
chiffres servent à comparer deux versions du service, pas à prédire la précision sur de vraies photos.

**À savoir :** 2 versos sur 50 `CIN_CONFIRMEE` avaient une CIN fausse. Le chiffre de contrôle de la norme ne voit pas toutes les
erreurs (`0` et `<` y ont la même valeur : un 0 final perdu passe inaperçu). Le numéro reste donc à relire.

## Données

N'utilisez que des cartes fictives ou votre propre CIN. Aucune image de CIN ne doit être commitée ni envoyée à un service externe.
