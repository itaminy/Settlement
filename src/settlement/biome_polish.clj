(ns settlement.biome-polish
  (:require [clojure.java.io :as io]
            [settlement.config :as config]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout])
  (:import [java.awt Graphics2D]
           [java.awt.image BufferedImage]
           [javax.imageio ImageIO]))

(def groups {:sand 12 :dry 12 :ruins 12 :oasis 8
             :rock 12 :snow 10 :alpine 12 :edge 12})

(def sheets
  (delay (into {} (for [[group n] groups
                        :let [image (ImageIO/read (io/resource (str "images/biome_v7_1_3/" (name group) ".png")))]]
                    [group (mapv #(.getSubimage image (* 32 %) 0 32 32) (range n))]))))

(defn- variant [cell group]
  (mod (hash [config/world-seed group cell]) (groups group)))

(defn- water-near? [cell]
  (some landscape/wet-cells (layout/neighbors cell)))

(defn- oasis-edge? [[x y :as cell]]
  (and (water-near? cell)
       (some (fn [[ox oy]] (<= (Math/hypot (- x ox) (- y oy)) 8.0))
             landscape/oasis-sites)))

(defn- edge-variant [cell]
  (let [adjacent (set (map landscape/biome (layout/neighbors cell)))
        variant (variant cell :edge)]
    (case (landscape/biome cell)
      :desert (cond (adjacent :swamp) 5 (adjacent :mountains) 6
                    (water-near? cell) 7 :else (if (even? variant) 4 10))
      :mountains (cond (water-near? cell) 8 (adjacent :snow) 2
                       (some adjacent [:conifer :deciduous]) (if (even? variant) 1 11)
                       :else 0)
      :snow (if (adjacent :mountains) 9 3))))

(defn- site-material [[_ y :as cell]]
  (when (and (>= y 56) (not (landscape/wet-cells cell))
             (not (layout/road-cells cell))
             (not ((:walls layout/canyon-region #{}) cell))
             (not ((:walls layout/mountain-region #{}) cell)))
    (let [biome (landscape/biome cell)
          adjacent (set (map landscape/biome (layout/neighbors cell)))]
      (case biome
        :desert (cond (oasis-edge? cell) :oasis
                      (or (water-near? cell) (some adjacent [:plains :swamp :mountains])) :edge
                      :else :sand)
        :mountains (if (or (water-near? cell) (some adjacent [:plains :conifer :deciduous :snow])) :edge :rock)
        :snow (if (some adjacent [:mountains :plains]) :edge :snow)
        nil))))

(def ^:private raw-materials
  (delay (into {} (keep (fn [cell]
                          (when-let [group (site-material cell)]
                            (let [slope (get-in layout/canyon-region [:field cell] 0.0)
                                  index (cond (= group :oasis) 5
                                              (= group :edge) (edge-variant cell)
                                              (and (= group :sand) (> slope 0.35))
                                              (+ 7 (mod (variant cell group) 3))
                                              :else (variant cell group))]
                              [cell [group index]]))))
               (landscape/cells))))

(defn- cover-materials [tiles]
  (reduce
   (fn [tiles group]
     (let [sites (sort-by (fn [[cell [_ index]]]
                            [(if (and (= group :edge) (#{0 4 10} index)) 0 1)
                             (hash [config/world-seed cell group]) cell])
                          (filter #(= group (first (val %))) tiles))
           by-index (group-by #(second (val %)) sites)
           spare (mapcat rest (sort-by key by-index))
           missing (remove by-index (if (= group :oasis) [5] (range (groups group))))]
       (reduce (fn [acc [[cell _] index]] (assoc acc cell [group index]))
               tiles (map vector spare missing))))
   tiles [:sand :rock :snow :edge :oasis]))

(def ^:private materials
  (delay (if config/release-polish? (cover-materials @raw-materials) @raw-materials)))

(def ^:private soft-tile
  (memoize
   (fn [group index]
     (let [^BufferedImage source (get-in @sheets [group index])
           tile (BufferedImage. 32 32 BufferedImage/TYPE_INT_ARGB)]
       (dotimes [y 32]
         (dotimes [x 32]
           (let [radius (Math/hypot (/ (- x 15.5) 15.0) (/ (- y 15.5) 15.0))
                 broken (* 0.08 (Math/sin (+ (* x 0.7) (* y 0.53) index)))
                 t (max 0.0 (min 1.0 (* 1.7 (- 0.92 radius broken))))
                 a (int (* (if (= group :edge) 95 102) t t (- 3.0 (* 2.0 t))))]
             (.setRGB tile x y (unchecked-int (bit-or (bit-shift-left a 24)
                                                        (bit-and 0xffffff (.getRGB source x y))))))))
       tile))))

(def ^:private biome-margin
  (memoize
   (fn [kind [cx cy]]
     (let [samples (vec (for [dy [-1 0 1] dx [-1 0 1]]
                          (let [p [(+ cx dx) (+ cy dy)]]
                            (if (and (config/in-bounds? p) (= kind (landscape/biome p))) 1.0 0.0))))
           thaw? (and config/release-polish? (= kind :snow))]
       (when (and (some pos? samples) (or thaw? (some zero? samples)))
         (let [tile (BufferedImage. 32 32 BufferedImage/TYPE_INT_ARGB)
               ^BufferedImage grass (get-in @sheets [:rock 5])
               ^BufferedImage snow (get-in @sheets (if (= kind :desert) [:sand 0] [:snow 0]))
               ^BufferedImage scree (get-in @sheets [:rock 2])
               ^BufferedImage shale (get-in @sheets [:rock 10])
               ^BufferedImage grit (get-in @sheets [:rock 3])]
           (dotimes [y 32]
             (dotimes [x 32]
               (let [px (+ 0.5 (/ x 32.0)) py (+ 0.5 (/ y 32.0))
                     ix (int px) iy (int py) u (- px ix) v (- py iy)
                     i (+ ix (* 3 iy))
                     mass (+ (* (- 1 u) (- 1 v) (samples i))
                             (* u (- 1 v) (samples (inc i)))
                             (* (- 1 u) v (samples (+ i 3)))
                             (* u v (samples (+ i 4))))
                     wx (+ (* cx 32) x) wy (+ (* cy 32) y)
                     grain (if thaw?
                             (/ (- (mod (hash [(quot wx 2) (quot wy 2)]) 27) 13) 135.0)
                             (* 0.11 (Math/sin (+ (* wx 0.32) (* wy 0.27)))))
                     patches (if thaw?
                               (+ (* 0.24 (Math/sin (+ (/ wx 63.0) (Math/sin (/ wy 39.0)))))
                                  (* 0.18 (Math/cos (- (/ wy 67.0) (/ wx 84.0))))
                                  (* 0.10 (Math/sin (+ (/ wx 19.0) (/ wy 21.0)))))
                               0.0)
                     blend (max 0.0 (min 1.0 (+ (* 1.55 (- mass 0.5)) 0.5 grain)))
                     a (int (* 255 (if thaw?
                                     (min 1.0 (* 3.4 mass))
                                     (min 1.0 (* 7 mass (- 1 mass))))))
                     rocky (if thaw?
                             (* (min 1.0 (* 1.4 mass))
                                (max 0.13 (min 0.95 (+ 0.53 patches (* 0.55 grain)))))
                             0.0)
                     blend (if thaw?
                             (* blend (max 0.01 (- (+ (* 0.95 grain) (* 0.58 patches)) 0.02)))
                             blend)
                     base (.getRGB grass x y)
                     stone (if thaw? (.getRGB scree (bit-and 31 (+ wx wy)) (bit-and 31 (- wx wy))) base)
                     slate (if thaw? (.getRGB shale (bit-and 31 (+ wx (* 2 wy))) y) base)
                     chips (if thaw? (.getRGB grit y (bit-and 31 (- wx wy))) base)
                     ice (.getRGB snow x y)
                     rgb (reduce (fn [color shift]
                                   (let [b (bit-and 255 (unsigned-bit-shift-right base shift))
                                         r (/ (+ (bit-and 255 (unsigned-bit-shift-right stone shift))
                                                 (bit-and 255 (unsigned-bit-shift-right slate shift))
                                                 (* 2 (bit-and 255 (unsigned-bit-shift-right chips shift)))) 4.0)
                                         b (+ b (* (- r b) rocky))
                                         s (bit-and 255 (unsigned-bit-shift-right ice shift))]
                                     (bit-or color (bit-shift-left (int (+ b (* (- s b) blend))) shift))))
                                 (bit-shift-left a 24) [16 8 0])]
                 (.setRGB tile x y (unchecked-int rgb)))))
           tile))))))

(defn draw-ground! [^Graphics2D graphics cells]
  (doseq [[x y :as cell] cells :let [[group index] (@materials cell)] :when group]
    (.drawImage graphics ^BufferedImage (soft-tile group index)
                (int (* x config/tile-size)) (int (* y config/tile-size))
                config/tile-size config/tile-size nil))
  (doseq [[x y :as cell] cells
          :let [kind (cond (and (>= y 91) (< x 50)) :snow
                           (and config/release-polish? (>= x 53) (>= y 56)) :desert)]
          :when (and kind (not (layout/road-cells cell)) (not (landscape/wet-cells cell)))
          :let [^BufferedImage tile (biome-margin kind cell)] :when tile]
    (.drawImage graphics tile (int (* x config/tile-size)) (int (* y config/tile-size))
                config/tile-size config/tile-size nil)))

(def ^:private prior-prop-sites
  (delay
    (into {}
          (for [[x y :as cell] (landscape/cells)
                :let [[group] (@materials cell)]
                :when (and group (not (layout/initial-objects cell)) (not (layout/decorations cell))
                           (not-any? #(or (layout/initial-objects %) (layout/road-cells %))
                                     (layout/neighbors cell))
                           (< (mod (hash [config/world-seed :prop cell]) 39) 4))
                :let [kind (case (landscape/biome cell)
                             :desert (cond (water-near? cell) :oasis
                                           (zero? (mod (hash [(quot x 5) (quot y 5)]) 4)) :ruins
                                           :else :dry)
                             :alpine)
                      index (variant cell kind)
                      index (if (and (= kind :oasis) (= index 5)) 7 index)]]
            [cell {:kind kind :variant index :position cell :image (get-in @sheets [kind index])
                   :width 32 :height 32 :x (+ (* x 64) 16) :y (+ (* y 64) 22)
                   :foot-y (+ (* y 64) 53)}]))))

(def ^:private foreground-masks
  (delay
    (for [[file x y w h] [["mountain_region_v7_1_1/southwest.png" -64 3136 3328 3328]
                           ["biome_v7_1_3/canyon.png" 3456 3648 2944 2752]]]
      [(ImageIO/read (io/resource (str "images/" file))) x y w h])))

(defn- open-foreground? [x y]
  (every? (fn [[^BufferedImage image ox oy w h]]
            (every? (fn [[dx dy]]
                      (let [px (- (+ (* x 64) dx) ox)
                            py (- (+ (* y 64) dy) oy)]
                        (or (not (and (<= 0 px (dec w)) (<= 0 py (dec h))))
                            (< (unsigned-bit-shift-right
                                (.getRGB image (quot (* px (.getWidth image)) w)
                                         (quot (* py (.getHeight image)) h)) 24)
                               100))))
                    (for [dx [20 28 36 44] dy [24 32 40 48 52]] [dx dy])))
          @foreground-masks))

(defn- prop-candidate? [[x y :as cell] group]
  (and (>= y 56) (not (layout/initial-objects cell)) (not (layout/decorations cell))
       (not (layout/road-cells cell)) (not (landscape/wet-cells cell))
       (not (get-in layout/canyon-region [:lifts cell]))
       (not ((:landings layout/mountain-region #{}) cell))
       (case group
         :oasis (and (= :desert (landscape/biome cell))
                     (some (fn [[ox oy]] (< (Math/hypot (- x ox) (- y oy)) 8.5))
                           landscape/oasis-sites))
         :alpine (#{:mountains :snow} (landscape/biome cell))
         :ruins (and (= :desert (landscape/biome cell)) (not (water-near? cell))
                     (not (oasis-edge? cell)) (not ((:pits layout/canyon-region #{}) cell)))
         :dry (and (= :desert (landscape/biome cell)) (not (water-near? cell))))
       (open-foreground? x y)))

(def ^:private release-prop-sites
  (delay
    (reduce
     (fn [placed group]
       (let [candidates (sort-by (fn [[x y :as cell]]
                                   [(if (and (= group :oasis) (water-near? cell)) 0 1)
                                    (hash [group config/world-seed x y]) cell])
                                 (filter #(prop-candidate? % group) (landscape/cells)))
             variants (remove #(and (= group :oasis) (= % 5)) (range (groups group)))]
         (reduce
          (fn [placed index]
            (if-let [[x y :as cell]
                     (first (remove (fn [[nx ny :as p]]
                                      (or (placed p)
                                          (some (fn [[px py]] (<= (+ (abs (- nx px)) (abs (- ny py))) 2))
                                                (keys placed))))
                                    candidates))]
              (assoc placed cell {:kind group :variant index :position cell
                                  :image (get-in @sheets [group index])
                                  :width 32 :height 32 :x (+ (* x 64) 16) :y (+ (* y 64) 22)
                                  :foot-y (+ (* y 64) 53)})
              placed))
          placed variants)))
     {} [:oasis :alpine :ruins :dry])))

(defn used-variants []
  (into (set (vals @materials))
        (map (juxt :kind :variant))
        (vals @(if config/release-polish? release-prop-sites prior-prop-sites))))

(defn placement [cell]
  ((if config/release-polish? @release-prop-sites @prior-prop-sites) cell))
