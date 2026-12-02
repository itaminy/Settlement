(require '[clojure.set :as set]
         '[settlement.biome-polish :as biome]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as rendering])

(import '[java.awt.image BufferedImage])

(defn- visible-prop-pixels [{:keys [x y width height image]} foreground]
  (count
   (for [i (range width) j (range height)
         :when (> (unsigned-bit-shift-right (.getRGB ^BufferedImage image i j) 24) 150)
         :when (not-any?
                (fn [{px :x py :y w :width h :height ^BufferedImage backdrop :image}]
                  (let [sx (- (+ x i) px) sy (- (+ y j) py)]
                    (and (<= 0 sx (dec w)) (<= 0 sy (dec h))
                         (> (unsigned-bit-shift-right (.getRGB backdrop sx sy) 24) 155))))
                foreground)]
     1)))

(let [expected (set (for [[group n] biome/groups index (range n)] [group index]))
      actual (biome/used-variants)
      objects layout/initial-objects
      reached (layout/reachable-cells objects layout/spawn-position)
      sprites (rendering/scene-sprites
               objects {:x 0 :y 3500 :width 6400 :height 2900} rendering/game-scenery)
      props (filter #(contains? % :variant) sprites)
      foreground (filter :local-occlusion? sprites)
      emitted (set (map (juxt :kind :variant) props))
      canyon layout/canyon-region
      mountain layout/mountain-region]
  (assert (= expected actual) (set/difference expected actual))
  (assert (= 43 (count emitted)) emitted)
  (doseq [prop props]
    (assert (<= 20 (visible-prop-pixels prop foreground))
            (select-keys prop [:kind :variant :position])))
  (assert (every? (fn [{p :position}]
                    (and (reached p) (not (objects p)) (not (layout/road-cells p))
                         (not (landscape/wet-cells p))))
                  props))
  (assert (= (+ (count reached) (count objects)) 10000))
  (println {:variants (count actual) :emitted-prop-variants (count emitted)
            :world-reachable (count reached) :world-blocked (count objects)
            :resources (count (filter (comp #{:tree :stone} val) objects))
            :desert-relief (count (filter (fn [[p h]] (or (> h 0.09) ((:depths canyon) p)))
                                         (:field canyon)))
            :desert-area (count (:field canyon)) :desert-reachable (count (:walkable canyon))
            :mountain-relief (count (filter #(>= (:height %) 0.1) (vals (:field mountain))))
            :mountain-area (count (:field mountain))
            :mountain-reachable (count (:walkable mountain))
            :objects-hash (hash objects)
            :geometry-hash (hash [objects layout/road-cells mountain canyon])}))
