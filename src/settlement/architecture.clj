(ns settlement.architecture
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [settlement.config :as config])
  (:import [java.awt Graphics2D RenderingHints]
           [java.awt.geom AffineTransform]
           [java.awt.image BufferedImage RescaleOp]
           [javax.imageio ImageIO]))

(def variants
  {:house ["porch-house" "small-timber-house" "log-house"]
   :sawmill ["small-sawmill" "large-sawmill"]
   :mine ["mine"]
   :watchtower ["wood-watchtower" "high-watchtower"]})

(defn model-id [kind [x y]]
  (let [models (variants kind)]
    (when (seq models)
      (nth models (mod (+ (* 31 x) (* 17 y)) (count models))))))

(def ^:private root "images/buildings_visual_v2_1/")

(def ^:private models
  (delay
    (let [entries (edn/read-string (slurp (io/resource (str root "models.edn"))))
          pages (into {} (for [page (distinct (map :page entries))]
                           [page (ImageIO/read (io/resource (str root "atlas-" page ".png")))]))]
      (into {} (for [{:keys [id page bounds] :as entry} entries
                     :let [[x y w h] bounds]]
                 [id (assoc entry :image (.getSubimage ^BufferedImage (pages page) x y w h))])))))

(defn- image [w h paint]
  (let [result (BufferedImage. w h BufferedImage/TYPE_INT_ARGB_PRE)
        g (.createGraphics result)]
    (try
      (.setRenderingHint g RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
      (paint g)
      (finally (.dispose g)))
    result))

(defn- banner [team]
  (when (#{:blue :red} team)
    (get @models (str "banner-" (name team)))))

(defn- draw-banner! [^Graphics2D g team x y w h]
  (when-let [{:keys [^BufferedImage image]} (banner team)]
    (.drawImage g image x y w h nil)))

(def ^:private building-image
  (memoize
   (fn [id team footprint-width footprint-height refined?]
     (let [{:keys [^BufferedImage image anchor sprite-size base]} (@models id)
           [w h] sprite-size
           [_ _ _ front] base
           [ax ay] anchor
           scale (min 1.0 (/ (- footprint-width 4.0) w)
                      (/ (- footprint-height 12.0) (max 1 (- front (second base)))))
           scaled #(int (Math/round (* scale %)))
           width (scaled w)
           height (scaled h)
           flag-w (if (banner team) 11 0)
           result (settlement.architecture/image (+ width flag-w) height
                    (fn [^Graphics2D g]
                      (.drawImage g image flag-w 0 width height nil)
                      (draw-banner! g team 0 (max 0 (- height (if refined? 42 37)))
                                    (if refined? 31 27) (if refined? 42 37))))
           result (if refined?
                    (.filter (RescaleOp. (float-array [1.06 1.07 1.065 1.0])
                                         (float-array [1 1 1 0]) nil) result nil)
                    result)]
       {:image result :model id :anchor [(+ flag-w (scaled ax)) (scaled (+ ay front))]}))))

(defn- draw-run! [^Graphics2D g direction]
  (let [{:keys [^BufferedImage image anchor module-step]} (@models "timber-wall--straight")
        [ax ay] anchor
        [pitch rise] module-step
        [dx dy sx] (case direction
                     1 [0 -32 0.29]
                     2 [32 0 0.90]
                     4 [0 32 -0.29]
                     8 [-32 0 -0.90])
        vx (/ dx (* 0.5 pitch))
        ;; The module's pitch includes a downward projection of its length.
        ;; Keep the vertical posts upright as the module is aligned to the grid.
        vy (/ (- dy (* 0.5 rise)) (* 0.5 pitch))
        tx (AffineTransform. (double (if (zero? dx) sx vx)) (double vy)
                              0.0 1.0
                              (- 40.0 (* ax (if (zero? dx) sx vx)))
                              (- 106.0 ay (* vy ax)))]
    (let [g2 (.create g)]
      (try
        (.clipRect g2 (if (= direction 8) 8 38) (if (= direction 4) 60 20)
                   (if (#{2 8} direction) 34 18)
                   (case direction 1 88 4 81 98))
        (.drawImage g2 image tx nil)
        (finally (.dispose g2))))))

(def ^:private fence-image
  (memoize
   (fn [mask team]
     (let [model (if (zero? mask) "palisade" "timber-wall--end")
           central (@models model)
           result (image 80 146
                         (fn [^Graphics2D g]
                           (doseq [bit [1 8 2 4] :when (pos? (bit-and bit mask))]
                             (draw-run! g bit))
                           (if (zero? mask)
                             (.drawImage g ^BufferedImage (:image central) 12 72 56 39 nil)
                             (let [^BufferedImage source (:image central)
                                   [w h] (:sprite-size central)]
                               (.drawImage g source 34 64 47 112 (- w 17) 0 (- w 4) h nil)))
                           (draw-banner! g team 37 73 14 27)))]
       {:image result :model model :anchor [40 106]}))))

(defn visual [position {:keys [kind team connections]} footprint-width footprint-height]
  (if (= kind :fence)
    (fence-image (or connections 0) team)
    (when-let [id (model-id kind position)]
      (building-image id team footprint-width footprint-height config/settlement-design?))))

(def town-building
  (memoize
   (fn [id width depth multiplier]
     (let [{:keys [^BufferedImage image anchor sprite-size base]} (@models id)
           [w h] sprite-size
           [ax ay] anchor
           [_ back _ front] base
           scale (min multiplier (/ (- width 4.0) w)
                      (/ (- depth 10.0) (max 1 (- front back))))
           scaled #(int (Math/round (* scale %)))
           sw (scaled w)
           sh (scaled h)
           raster (settlement.architecture/image sw sh
                    (fn [^Graphics2D g] (.drawImage g image 0 0 sw sh nil)))]
       {:image raster :anchor [(scaled ax) (scaled (+ ay front))]}))))

(def town-wall
  (memoize
   (fn [orientation]
     (let [id (if (= orientation :corner) "stone-wall--corner" "stone-wall--straight")
           {:keys [^BufferedImage image anchor module-step]} (@models id)
           [ax ay] anchor
           [pitch rise] module-step
           sx (case orientation :vertical 0.38 (/ 68.0 pitch))
           sy (/ (if (= orientation :vertical) (- 64.0 rise) (- rise)) pitch)
           raster (settlement.architecture/image 64 144
                    (fn [^Graphics2D g]
                      (.drawImage g image (AffineTransform. (double sx) (double sy) 0.0 1.0
                                                            (- 32.0 (* sx ax))
                                                            (- 96.0 ay (* sy ax))) nil)))]
       {:image raster :anchor [32 96]}))))

(def open-gate
  (memoize
   (fn [id]
     (let [{:keys [^BufferedImage image]} (@models id)
           w (.getWidth image)
           h (.getHeight image)
           left (int (* w 0.34))
           right (int (* w 0.66))
           low (int (* h 0.42))
           result (settlement.architecture/image 210 h
                    (fn [^Graphics2D g]
                      (.drawImage g image 0 0 73 h 0 0 left h nil)
                      (.drawImage g image 137 0 210 h right 0 w h nil)
                      (.drawImage g image 73 0 137 low left 0 right low nil)))]
       {:image result :anchor [105 (- h 5)]}))))
