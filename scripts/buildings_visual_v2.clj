(require '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[settlement.config :as config]
         '[settlement.forest-library :as forest-library]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as render])

(import '[javax.imageio ImageIO] '[java.awt Color] '[java.awt.image BufferedImage])

(def visual-models
  (delay
    (let [entries (edn/read-string (slurp (io/resource "images/buildings_visual_v2/models.edn")))
          pages (into {} (for [page (set (map :page entries))
                               :let [source (ImageIO/read (io/resource (str "images/buildings_visual_v2/atlas-" page ".png")))
                                     target (forest-library/v2-bitmask (.getWidth source) (.getHeight source))
                                     g (.createGraphics target)]]
                           (do (try (.drawImage g source 0 0 nil) (finally (.dispose g)))
                               [page target])))]
      (into {} (for [{:keys [id page bounds] :as item} entries
                     :let [[x y w h] bounds]]
                 [id (assoc item :image (.getSubimage ^BufferedImage (pages page) x y w h))])))))

(defn models-in [category]
  (sort-by :id (filter #(= category (:category %)) (vals @visual-models))))

(def preview-assets (atom []))

(def ^:private preview-shadow
  (memoize
   (fn [span]
     (let [image (BufferedImage. (+ span 22) 36 BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)]
       (try
         (doseq [[x y w h alpha] [[3 6 (+ span 15) 26 14] [7 10 (+ span 5) 20 22] [11 14 span 12 38]]]
           (.setColor g (Color. 33 35 25 alpha))
           (.fillOval g x y w h))
         (finally (.dispose g)))
       image))))

(defn visual-layer [id x y]
  (let [{:keys [image category anchor sprite-size base] :as model} (@visual-models id)
        _ (assert model id)
        [ax ay] anchor [w h] sprite-size
        front (get base 3 0)
        grounded? (#{"residential" "industry" "civic" "defence" "segment"} category)
        spread (max 12 (quot (* w 2) 3))]
    (cond-> {:kind :preview-building :model id :x (- x ax) :y (- y ay) :width w :height h
             :foot-y (+ y front) :image image :natural? true
             :building? (boolean grounded?)}
      grounded? (assoc :forest-shadow {:image (preview-shadow spread)
                                        :x (- x (quot spread 2) 3) :y (- y 13)}))))

(defn structure-layers [[id x y team]]
  (let [main (visual-layer id x y)
        [left _ right front] (:base (@visual-models id))]
    (cond-> [main]
      (#{:blue :red} team)
      (conj (assoc (visual-layer (str "banner-" (name team)) (+ x right -15) (+ y front 3))
                   :kind :preview-banner)))))

(def ^:private preview-landmarks
  {:house "porch-house" :sawmill "small-sawmill" :watchtower "wood-watchtower"
   :well "roofed-well" :fence "timber-fence"})

(def ^:private landmark-sprite
  (memoize
   (fn [id center-x foot-y]
     (let [front (get-in @visual-models [id :base 3] 0)]
       (assoc (visual-layer id center-x (- foot-y front))
              :model nil :showcase-landmark? true)))))

(defn- showcase-landmark [{:keys [kind x width foot-y] :as layer}]
  (if-let [id (preview-landmarks kind)]
    (landmark-sprite id (+ x (quot width 2)) foot-y)
    layer))

(defn with-building-preview [run]
  (let [prior render/scene-sprites]
    (with-redefs [render/scene-sprites
                  (fn
                    ([objects camera] (render/scene-sprites objects camera {}))
                    ([objects camera scenery]
                     (let [existing (prior objects camera scenery)
                           extra (filter #(render/intersects? camera %) @preview-assets)]
                       (if (seq extra)
                         (sort-by (juxt :foot-y :x :kind) (concat (map showcase-landmark existing) extra))
                         existing))))]
      (run))))

(defn- safe-footing? [objects [x y] [w h]]
  (let [left (- x (quot (dec w) 2)) top (- y (quot (dec h) 2))]
    (every? (fn [p] (and (config/in-bounds? p) (not (objects p)) (not (layout/road-cells p))
                         (not (landscape/wet-cells p))))
            (for [i (range left (+ left w)) j (range top (+ top h))] [i j]))))

(defn- anchor-candidates [[x y]]
  (sort-by (fn [[a b :as p]] [(+ (abs (- a x)) (abs (- b y))) p])
           (for [a (range (- x 6) (+ x 7)) b (range (- y 6) (+ y 7))] [a b])))

(defn blueprint [center rows]
  (let [[cx cy] center]
    (loop [rows (seq rows) used [] result []]
      (if-let [[id dx dy team] (first rows)]
        (let [desired [(+ cx dx) (+ cy dy)]
              [w h :as footprint] (:footprint (@visual-models id))
              [x y] (or (first (for [p (anchor-candidates desired)
                                     :when (and (safe-footing? layout/initial-objects p footprint)
                                                (every? (fn [[ax ay aw ah]]
                                                          (or (> (abs (- ax (first p))) (/ (+ aw w) 2.0))
                                                              (> (abs (- ay (second p))) (/ (+ ah h) 2.0))))
                                                        used))]
                                 p))
                        desired)]
          (recur (next rows) (conj used [x y w h])
                 (conj result [id (+ (* x 64) 32) (+ (* y 64) 37) team])))
        result))))
