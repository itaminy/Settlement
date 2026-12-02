(require '[clojure.edn :as edn]
         '[clojure.java.io :as io]
         '[clojure.string :as str])
(import '[javax.imageio ImageIO])

(def category-counts
  {:peak 4 :ridge 5 :plateau 4 :foothill 4 :cliff 3 :debris 6})

(defn category [id]
  (let [prefix (first (str/split id #"-"))]
    (case prefix
      ("ridge" "plateau" "foothill" "cliff") (keyword prefix)
      "assembly" :ridge
      ("rock" "scree") :debris
      :peak)))

(def version (or (first *command-line-args*) "mountain_visual_v3"))
(def root (str "images/" version "/"))
(def v31? (= version "mountain_visual_v3_1"))
(def catalog (edn/read-string (slurp (io/resource (str root "library.edn")))))
(def reference (when v31? (edn/read-string (slurp (io/resource "images/mountain_visual_v3/library.edn")))))
(def assembly (when v31? (edn/read-string (slurp (io/resource (str root "assembly.edn"))))))
(def bounds (when v31? (edn/read-string (slurp (io/resource (str root "bounds.edn"))))))

(assert (= category-counts (frequencies (map category (keys catalog)))))
(when v31? (assert (= (set (keys reference)) (set (keys catalog)))))

(defn image-size [filename]
  (let [resource (io/resource (str root filename))]
    (assert resource (str "Missing image " filename))
    (let [image (ImageIO/read resource)]
      (assert (.hasAlpha (.getColorModel image)) filename)
      [(.getWidth image) (.getHeight image)])))

(doseq [[id {:keys [anchor-x anchor-y cells height width depth collision
                    connections plateau approaches approach-path draw]}] (sort-by key (merge catalog assembly))]
  (let [[w h :as size] (image-size (str id ".png"))]
    (assert (= size (image-size (str id "-shadow.png"))) id)
    (when v31?
      (assert (= size (image-size (str id "-ground.png"))) id)
      (assert (= 2 (count (bounds id))) id)
      (doseq [[l t r b] (bounds id)]
        (assert (and (< 0 l r w) (< 0 t b h)) id))
      (when-let [before (get reference id)]
        (assert (= [anchor-x anchor-y width depth]
                   ((juxt :anchor-x :anchor-y :width :depth) before)) id)
        (when (#{:peak :ridge} (category id))
          (assert (<= (abs (- height (:height before))) 0.85) id))))
    (assert (and (pos? w) (pos? h)
                 (integer? anchor-x) (<= 0 anchor-x w)
                 (integer? anchor-y) (<= 0 anchor-y h)
                 (pos? height) (pos? width) (pos? depth)
                 (seq cells) (every? (fn [p] (and (= 2 (count p)) (every? integer? p))) cells))
            id)
    (assert (= :footprint collision) id)
    (assert (and (= 2 (count connections))
                 (< (ffirst connections) (first (second connections)))
                 (every? cells (concat connections plateau approaches))) id)
    (assert (= {:pixels-per-cell 32 :elevation 57 :shadow-layer :ground} draw) id)
    (when (= :plateau (category id))
      (assert (and (seq plateau) (seq approaches)) id))
    (when (and v31? (= id "plateau-ramp"))
      (assert (and (<= 5 (count approach-path))
                   (every? cells approach-path)
                   (plateau (peek approach-path))
                   (every? (fn [[[x y] [to-x to-y]]]
                             (and (<= (abs (- x to-x)) 1) (= 1 (- y to-y))))
                           (partition 2 1 approach-path))) id))
    (println (pr-str {:model id :category (category id) :png size :height height
                      :width width :depth depth :footprint (count cells)}))))
