(ns settlement.meadows
  (:require [clojure.java.io :as io]
            [settlement.config :as config]
            [settlement.forest-ground :as forest]
            [settlement.forest-library :as sprites]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout])
  (:import [java.awt Graphics2D RenderingHints]
           [java.awt.image BufferedImage]
           [javax.imageio ImageIO]))

(defn- atlas [name cols side n]
  (let [image (ImageIO/read (io/resource (str "images/meadows_v7_2_3/" name ".png")))]
    (mapv (fn [i] (.getSubimage image (* (mod i cols) side) (* (quot i cols) side) side side))
          (range n))))

(def materials (delay (atlas "surfaces" 6 64 22)))
(def plants (delay (atlas "vegetation" 8 32 40)))
(def ^:private pixels
  (delay (mapv (fn [^BufferedImage i] (.getRGB i 0 0 64 64 nil 0 64)) @materials)))

(def ^:private protected?
  (memoize
   (fn [[_ y :as p]]
     (or (>= y 48) (not (config/in-bounds? p))
         (landscape/wet-cells p) (landscape/bridge-cells p)
         (some landscape/wet-cells (layout/neighbors p))))))

(defn surface? [p]
  (and (not (protected? p)) (= :plains (landscape/biome p))))

(def meadow-family
  (memoize
   (fn [[x y :as p]]
     (let [seed (* (mod config/world-seed 997) 0.031)
           patch (+ (Math/sin (+ seed (* 0.36 x) (* 0.20 y)))
                    (* 0.60 (Math/cos (+ seed (* 0.21 y) (* -0.67 x)))))
           glade (+ (Math/sin (+ (* 0.28 x) (* -0.37 y) seed))
                    (* 0.42 (Math/cos (+ (* 0.83 x) y))))
           margin (or (forest/site p) (some forest/site (layout/neighbors p)))]
       (cond
         (layout/clearing? p) :green
         margin :edge
         (> patch 0.65) :dry
         (> glade 0.49) :tall
         (< patch -0.55) :flowers
         :else :green)))))

(def ^:private corner
  (memoize
   (fn [x y]
     (let [p [x y]
           options (case (meadow-family p)
                     :green [0 1 2 3 20] :flowers [4 5 6 7]
                     :tall [8 9 10 11] :dry [12 13 14 15 21]
                     :edge [16 17 18 19])
           cells [[(dec x) (dec y)] [x (dec y)] [(dec x) y] [x y]]
           strength (/ (count (filter surface? cells)) 4.0)]
       [(@pixels (nth options (mod (hash [config/world-seed :grass p]) (count options))))
        strength]))))

(defn- mix-channel ^long [^long a ^long b ^long shift ^double t]
  (let [x (bit-and 255 (unsigned-bit-shift-right a shift))
        y (bit-and 255 (unsigned-bit-shift-right b shift))]
    (bit-shift-left (long (+ x (* t (- y x)))) shift)))

(defn- mix-rgb ^long [^long a ^long b ^double t]
  (bit-or (mix-channel a b 16 t) (mix-channel a b 8 t) (mix-channel a b 0 t)))

(defn- write-cell! [^ints buffer stride offset x y]
  (let [[^ints nw a] (corner x y) [^ints ne b] (corner (inc x) y)
        [^ints sw c] (corner x (inc y)) [^ints se d] (corner (inc x) (inc y))
        edge? (fn [p] (or (protected? p) (not= :plains (landscape/biome p))))
        west? (edge? [(dec x) y]) east? (edge? [(inc x) y])
        north? (edge? [x (dec y)]) south? (edge? [x (inc y)])]
    (dotimes [v 32]
      (let [t (/ (+ v 0.5) 32.0)
            left (+ (double a) (* t (- (double c) (double a))))
            right (+ (double b) (* t (- (double d) (double b))))
            fade-y (min 1.0 (if north? (* 2.5 t) 1.0)
                        (if south? (* 2.5 (- 1.0 t)) 1.0))
            row (* 64 (bit-and (+ (* y 32) v) 63))]
        (dotimes [u 32]
          (let [s (/ (+ u 0.5) 32.0)
                fade-x (min 1.0 (if west? (* 2.5 s) 1.0)
                            (if east? (* 2.5 (- 1.0 s)) 1.0))
                alpha (long (* 251.0 fade-x fade-y (+ left (* s (- right left)))))
                i (+ row (bit-and (+ (* x 32) u) 63))
                rgb (mix-rgb (mix-rgb (aget nw i) (aget ne i) s)
                             (mix-rgb (aget sw i) (aget se i) s) t)]
            (aset-int buffer (+ offset (* v stride) u)
                      (unchecked-int (bit-or (bit-shift-left alpha 24) rgb)))))))))

(def ^:private meadow-chunk
  (memoize
   (fn [cx cy]
     (let [cells (for [dy (range 5) dx (range 5)
                       :let [x (+ (* 5 cx) dx) y (+ (* 5 cy) dy)]
                       :when (surface? [x y])]
                   [x y dx dy])]
       (when (seq cells)
         (let [im (BufferedImage. 160 160 BufferedImage/TYPE_INT_ARGB_PRE)
               buf (int-array (* 160 160))]
           (doseq [[x y dx dy] cells]
             (write-cell! buf 160 (+ (* dy 5120) (* dx 32)) x y))
           (.setRGB im 0 0 160 160 buf 0 160)
           im))))))

(defn draw! [^Graphics2D graphics {:keys [x y width height]}]
  (when (< y 3072)
    (let [previous (.getRenderingHint graphics RenderingHints/KEY_INTERPOLATION)]
      (try
        (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        (doseq [cy (range (max 0 (quot (long y) 320)) (inc (quot (long (+ y height -1)) 320)))
                cx (range (max 0 (quot (long x) 320)) (inc (quot (long (+ x width -1)) 320)))
                :let [^BufferedImage im (meadow-chunk cx cy)] :when im]
          (.drawImage graphics im (* cx 320) (* cy 320) 320 320 nil))
        (finally
          (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION
                             (or previous RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)))))))

(defn road-finish? [p] (and (not (protected? p)) (#{:plains :deciduous :conifer} (landscape/biome p))))

(def ^:private plant-sprite
  (memoize
   (fn [id size]
     (let [image (BufferedImage. size size BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)
           target (sprites/v2-bitmask size size)]
       (try
         (.setRenderingHint g RenderingHints/KEY_INTERPOLATION
                            RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
         (.drawImage g ^BufferedImage (@plants id) 0 0 size size nil)
         (finally (.dispose g)))
       (.setRGB target 0 0 size size (.getRGB image 0 0 size size nil 0 size) 0 size)
       target))))

(def placement
  (memoize
   (fn [[x y :as p]]
     (when (and (surface? p) (not (layout/road-cells p)) (not (layout/initial-objects p))
                (not (layout/start-area? p)) (not (layout/house-clearance? p)))
       (let [family (meadow-family p)
             density (mod (hash [config/world-seed (quot (+ x 1) 3) (quot y 3) :grove]) 10)
             choices (case family
                       :flowers [0 0 0 2 3 6] :tall [1 1 1 2 3]
                       :dry [2 5 5 7] :edge [2 3 4 6 7] [2 2 3 7])
             slot (mod (hash [config/world-seed p :placement]) 29)]
         (when (< slot (+ (if (#{:flowers :tall} family) 9 3) density))
           (let [kind (nth choices (mod (hash [p :kind]) (count choices)))
                 id (+ (* kind 5) (mod (hash [p :variant]) 5))
                 size (case kind 0 42 1 46 6 39 32)
                 sx (+ (* x 64) 8 (mod (hash [p :x]) 10))
                 sy (+ (* y 64) 9 (mod (hash [p :y]) 12))]
             {:kind :meadow-decor
              :position p :meadow-variant id :width size :height size
              :x sx :y sy :foot-y (+ sy (quot (* size 26) 32))
              :image (plant-sprite id size)})))))))
