(ns settlement.wetlands
  (:require [clojure.java.io :as io]
            [settlement.config :as config]
            [settlement.forest-library :as sprites]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout]
            [settlement.water-study :as water-art])
  (:import [java.awt Color Graphics2D RenderingHints]
           [java.awt.image BufferedImage]
           [javax.imageio ImageIO]))

(defn- atlas [file columns n size]
  (let [^BufferedImage parent (ImageIO/read (io/resource (str "images/wetlands_v7_2_4/" file ".png")))]
    (mapv #(.getSubimage parent (* size (mod % columns)) (* size (quot % columns)) size size)
          (range n))))

(def ground (delay (atlas "ground" 4 16 64)))
(def vegetation (delay (atlas "plants" 8 32 48)))
(def ^:private cutout-plants
  (delay (mapv (fn [^BufferedImage source]
                 (let [target (sprites/v2-bitmask 48 48)]
                   (.setRGB target 0 0 48 48 (.getRGB source 0 0 48 48 nil 0 48) 0 48)
                   target))
               @vegetation)))
(def ^:private reed-clump
  (memoize
   (fn [id]
     (let [image (sprites/v2-bitmask 56 48)
           g (.createGraphics image)]
       (try
         (.drawImage g ^BufferedImage (@cutout-plants (mod (+ id 3) 8)) 8 1 nil)
         (.drawImage g ^BufferedImage (@cutout-plants id) 0 0 nil)
         (finally (.dispose g)))
       image))))
(def water-plants (delay (atlas "water" 5 10 32)))
(def banks (delay (atlas "banks" 4 8 32)))
(def ^:private ground-pixels
  (delay (mapv (fn [^BufferedImage image] (.getRGB image 0 0 64 64 nil 0 64)) @ground)))

(defn local? [[x y :as p]]
  (and (config/in-bounds? p) (or (< y 50) (and (>= x 52) (< y 57)))))

(defn- swamp? [p] (= :swamp (landscape/biome p)))
(defn- safe? [p]
  (and (local? p) (not (layout/road-cells p)) (not (landscape/bridge-cells p))))

(defn- neighbors [[x y]]
  [[x (dec y)] [(inc x) y] [x (inc y)] [(dec x) y]])

(defn- seeded [p tag] (hash [config/world-seed p tag]))

(defn- dominant [p]
  (cond
    (not (safe? p)) nil
    (landscape/wet-cells p) (when (= [0 0 0 0] (landscape/shore-masks p)) :water)
    (not= [1 1 1 1] (landscape/shore-masks p)) nil
    (some landscape/wet-cells (neighbors p)) :bank
    (swamp? p) :swamp))

(def ^:private material-corner
  (memoize
   (fn [x y]
     (let [p [x y]
           near [[x y] [(dec x) y] [x (dec y)] [(dec x) (dec y)]]
           wet (count (filter landscape/wet-cells near))
           marsh (count (filter swamp? near))
           family (cond (> wet 0) 12
                        (< marsh 2) 12
                        (< (Math/sin (+ (* 0.61 x) (* 0.24 y))) -0.32) 4
                        (> (Math/cos (+ (* 0.32 y) (* -0.19 x))) 0.4) 8
                        :else 0)
           opacity (* 0.25 (count (filter #(#{:swamp :bank} (dominant %)) near)))]
       [(@ground-pixels (+ family (mod (seeded p :mud) 4))) opacity]))))

(defn- mix-channel ^long [^long a ^long b ^long shift ^double t]
  (let [x (bit-and 255 (unsigned-bit-shift-right a shift))
        y (bit-and 255 (unsigned-bit-shift-right b shift))]
    (bit-shift-left (long (+ x (* t (- y x)))) shift)))

(defn- mix-rgb ^long [^long a ^long b ^double t]
  (bit-or (mix-channel a b 16 t) (mix-channel a b 8 t) (mix-channel a b 0 t)))

(defn- style-land! [^ints pixels offset [x y :as p]]
  (let [[^ints nw a] (material-corner x y)
        [^ints ne b] (material-corner (inc x) y)
        [^ints sw c] (material-corner x (inc y))
        [^ints se d] (material-corner (inc x) (inc y))
        [n e s w] (mapv #(some? (#{:swamp :bank} (dominant %))) (neighbors p))]
    (dotimes [v 32]
      (let [t (/ (+ v 0.5) 32.0)
            left (+ (double a) (* t (- (double c) (double a))))
            right (+ (double b) (* t (- (double d) (double b))))
            fade-y (min 1.0 (if n 1.0 (* 3 t)) (if s 1.0 (* 3 (- 1 t))))
            row (* 64 (bit-and (+ (* y 32) v) 63))]
        (dotimes [u 32]
          (let [q (/ (+ u 0.5) 32.0)
                fade-x (min 1.0 (if w 1.0 (* 3 q)) (if e 1.0 (* 3 (- 1 q))))
                alpha (long (* 225 fade-x fade-y (+ left (* q (- right left)))))
                i (+ row (bit-and (+ (* x 32) u) 63))
                rgb (mix-rgb (mix-rgb (aget nw i) (aget ne i) q)
                             (mix-rgb (aget sw i) (aget se i) q) t)
                rgb (if (and config/final-polish? (<= 54 x 76) (<= 55 y 56))
                      (mix-rgb rgb 0x93825b (* 0.31 (/ (+ (- y 55) t) 2.0)))
                      rgb)]
            (aset-int pixels (+ offset (* v 160) u)
                      (unchecked-int (bit-or (bit-shift-left alpha 24) rgb)))))))))

(def ^:private water-pixels
  (memoize
   (fn [cx cy]
     (when-let [^BufferedImage image (water-art/world-art-image cx cy)]
       (.getRGB image 0 0 320 320 nil 0 320)))))

(defn- wet-color? [^long argb]
  (let [red (bit-and 255 (unsigned-bit-shift-right argb 16))
        blue (bit-and 255 argb)]
    (and (>= (bit-and 255 (unsigned-bit-shift-right argb 24)) 150) (> blue (+ red 8)))))

(def ^:private distance-stride 188)

(defn- fill-coast-mask! [^bytes data x0 y0]
  (let [xmin (max 0 (- x0 14))
        xmax (min 3200 (+ x0 distance-stride -14))]
    (doseq [y (range (max 0 (- y0 14)) (min 3200 (+ y0 distance-stride -14)))
            cx (range (quot xmin 320) (inc (quot (dec xmax) 320)))
            :let [origin (* 320 cx)
                  start (max xmin origin)
                  end (min xmax (+ origin 320))
                  row (* 320 (mod y 320))
                  dest (+ 14 (- start x0) (* distance-stride (+ 14 (- y y0))))
                  ^ints source (water-pixels cx (quot y 320))]]
      (if source
        (dotimes [i (- end start)]
          (when (wet-color? (aget source (+ row (- start origin) i)))
            (aset-byte data (+ dest i) (byte 60))))
        (doseq [tx (range (quot start 32) (inc (quot (dec end) 32)))
                :when (= [0 0 0 0] (landscape/shore-masks [tx (quot y 32)]))
                x (range (max start (* tx 32)) (min end (* (inc tx) 32)))]
          (aset-byte data (+ dest (- x start)) (byte 60)))))))

(defn- coast-distance [x0 y0]
  ;; Two chamfer passes over a padded mask so nearby tiles share one contour.
  (let [data (byte-array (* distance-stride distance-stride))]
    (fill-coast-mask! data x0 y0)
    (doseq [[order direction] [[(range 1 (dec distance-stride)) 1]
                               [(range (- distance-stride 2) 0 -1) -1]]
            :let [vertical (* direction distance-stride)]
            y order x order
            :let [i (+ x (* y distance-stride))]
            :when (pos? (aget data i))]
      (aset-byte data i
                 (byte (min (aget data i) (+ 3 (aget data (- i direction)))
                            (+ 3 (aget data (- i vertical)))
                            (+ 4 (aget data (- i vertical direction)))
                            (+ 4 (aget data (+ (- i vertical) direction)))))))
    data))

(defn- paint-water! [^ints pixels cx cy]
  (let [x0 (* cx 160) y0 (* cy 160)
        ^bytes distances (coast-distance x0 y0)
        sites (for [j (range 5) i (range 5)] [(+ (* cx 5) i) (+ (* cy 5) j)])
        eligible (boolean-array (map safe? sites))
        moss (when config/final-polish?
               (double-array
                (for [j (range 6) i (range 6)
                      :let [x (+ (* cx 5) i) y (+ (* cy 5) j)]]
                  (* 0.25 (count (filter swamp? [[x y] [(dec x) y] [x (dec y)] [(dec x) (dec y)]]))))))]
    (doseq [v (range 160) u (range 160)
            :let [distance (aget distances (+ 14 u (* distance-stride (+ 14 v))))
                  col (quot u 32) row (quot v 32)
                  tile (+ col (* 5 row))]
            :when (and (<= 1 distance (if moss 60 41)) (aget eligible tile))]
      (let [x (+ x0 u) y (+ y0 v)
            local-fade (min 1.0 (if (= 56 (quot y 32)) (/ (- 32 (mod y 32)) 9.0) 1.0))
            ripple (+ 0.82 (* 0.18 (Math/sin (+ (* x 0.19) (* y 0.23)))))
            weight (if moss
                     (let [^doubles field moss
                           at (+ col (* 6 row))
                           s (/ (mod u 32) 32.0) t (/ (mod v 32) 32.0)
                           a (aget field at) b (aget field (inc at))
                           c (aget field (+ at 6)) d (aget field (+ at 7))
                           top (+ a (* s (- b a)))
                           bottom (+ c (* s (- d c)))]
                       (+ top (* t (- bottom top))))
                     0.0)
            low (mix-rgb 0x315d55 0x2c5744 weight)
            high (mix-rgb 0x83946c 0x466e50 weight)
            alpha (long (* local-fade ripple (max (* 53 weight) (- 47 distance))))
            tint (mix-rgb low high (min 1.0 (/ distance 29.0)))]
        (when (pos? alpha)
          (aset-int pixels (+ u (* v 160)) (unchecked-int (bit-or (bit-shift-left alpha 24) tint))))))))

(def ^:private background-chunk
  (memoize
   (fn [cx cy]
     (let [cells (for [j (range 5) i (range 5)
                       :let [p [(+ (* cx 5) i) (+ (* cy 5) j)]
                             family (dominant p)]
                       :when family]
                   [i j p family])]
       (when (seq cells)
         (let [result (BufferedImage. 160 160 BufferedImage/TYPE_INT_ARGB_PRE)
               data (int-array (* 160 160))]
           (doseq [[i j p family] cells :when (not= :water family)
                   :let [offset (+ (* i 32) (* j 5120))]]
             (style-land! data offset p))
           (when (some (fn [[i j p family]] (or (= :water family) (= :bank family))) cells)
             (paint-water! data cx cy))
           (.setRGB result 0 0 160 160 data 0 160)
           result))))))

(defn- placement-layer [kind p variant image x y w h feet]
  {:kind kind :position p :wetland-variant variant :image image
   :x x :y y :width w :height h :foot-y feet})

(def placement
  (memoize
   (fn [[x y :as p]]
     (let [family (dominant p)
           group (mod (seeded [(quot x 3) (quot y 3)] :colonies) 13)
           sample (mod (seeded p :wetland-plant) 19)
           bank? (= family :bank)
           variant (mod (seeded p :wetland-form) 4)
           reed-bed? (and config/final-polish? (swamp? p) (>= group 8)
                          (some landscape/wet-cells (neighbors p)))]
       (when (and (#{:bank :swamp} family)
                  (not (layout/initial-objects p)) (not (layout/house-clearance? p))
                  (not-any? landscape/bridge-cells (neighbors p))
                  (not-any? layout/road-cells (neighbors p))
                  (< sample (+ (if bank? 5 3) group (if reed-bed? 5 0))))
         (let [available (if bank? [0 0 1 1 2 3 4 7] [0 1 2 2 3 4 5 6 7])
               category (if reed-bed? (mod (seeded p :wetland-kind) 2)
                            (nth available (mod (seeded p :wetland-kind) (count available))))
               id (+ (* category 4) variant)
               sx (+ (* x 64) 6 (mod (seeded p :px) 8))
               sy (+ (* y 64) 5 (mod (seeded p :py) 9))]
           (if reed-bed?
             (placement-layer :wetland-plant p id (reed-clump id) (- sx 4) sy 56 48 (+ sy 40))
             (placement-layer :wetland-plant p id (@cutout-plants id) sx sy 48 48 (+ sy 40)))))))))

(def ^:private water-site
  (memoize
   (fn [[x y :as p]]
     (when (and (= :water (dominant p))
                (or (swamp? p) (some #(not (landscape/wet-cells %)) (neighbors p)))
                (not-any? landscape/bridge-cells (neighbors p))
                (< (mod (seeded p :pads) 20) (if (swamp? p) 10 3)))
       (let [id (mod (seeded p :pad-kind) 10)]
         {:image (@water-plants id) :pos p :x (+ (* x 64) 15 (mod (seeded p :pad-x) 10))
          :y (+ (* y 64) 14 (mod (seeded p :pad-y) 12))
          :phase (mod (seeded p :ripple) 37)})))))

(def ^:private water-sites-by-chunk
  (memoize
   (fn [cx cy]
     (vec (keep water-site (for [x (range (* 5 cx) (* 5 (inc cx)))
                                y (range (* 5 cy) (* 5 (inc cy)))]
                            [x y]))))))

(def ^:private reflection
  (memoize
   (fn [id]
     (let [^BufferedImage src (@vegetation id)
           dst (BufferedImage. 48 23 BufferedImage/TYPE_INT_ARGB_PRE)]
       (dotimes [y 23]
         (dotimes [x 48]
           (let [a (unsigned-bit-shift-right (.getRGB src (mod (+ x (quot y 3)) 48) (- 45 (* y 2))) 24)
                 opacity (quot (* a (- 24 y)) 125)]
             (.setRGB dst x y (unchecked-int (bit-or (bit-shift-left opacity 24) 0x304f42))))))
       dst))))

(def ^:private reflection-site
  (memoize
   (fn [[x y :as p]]
     (when (= :water (dominant p))
       (when-let [{:keys [wetland-variant]}
                  (some placement [[x (dec y)] [x (- y 2)]
                                   [(dec x) (dec y)] [(inc x) (dec y)]])]
         (when (< wetland-variant 16)
           (reflection wetland-variant)))))))

(defn- visible [[x y width height]]
  (for [j (range (max 0 (quot (long y) 64)) (min 57 (inc (quot (long (+ y height)) 64))))
        i (range (max 0 (quot (long x) 64)) (min 100 (inc (quot (long (+ x width)) 64))))]
    [i j]))

(def ^:private bank-fragment
  (memoize
   (fn [[x y :as p]]
     (when (and (= :bank (dominant p))
                (not-any? landscape/bridge-cells (neighbors p)))
       (let [direction (first (keep-indexed (fn [i q] (when (landscape/wet-cells q) i)) (neighbors p)))
             id (mod (seeded p :bank) 8)
             im (BufferedImage. 32 32 BufferedImage/TYPE_INT_ARGB_PRE)
             g (.createGraphics im)]
         (try
           (.rotate g (* direction (/ Math/PI 2)) 16.0 16.0)
           (.drawImage g ^BufferedImage (@banks id) 0 0 nil)
           (finally (.dispose g)))
         im)))))

(defn draw! [^Graphics2D graphics {:keys [x y width height]}]
  (when (< y 3648)
    (let [old (.getRenderingHint graphics RenderingHints/KEY_INTERPOLATION)]
      (try
        (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        (doseq [cy (range (max 0 (quot (long y) 320)) (inc (quot (long (+ y height -1)) 320)))
                cx (range (max 0 (quot (long x) 320)) (inc (quot (long (+ x width -1)) 320)))
                :let [^BufferedImage im (background-chunk cx cy)] :when im]
          (.drawImage graphics im (* cx 320) (* cy 320) 320 320 nil))
        (doseq [[cx cy :as p] (visible [x y width height])]
          (when-let [^BufferedImage im (bank-fragment p)]
            (.drawImage graphics im (* cx 64) (* cy 64) 64 64 nil))
          (when-let [^BufferedImage im (reflection-site p)]
            (.drawImage graphics im (+ 8 (* cx 64)) (+ 3 (* cy 64)) nil))
          (when-let [{:keys [^BufferedImage image x y]} (water-site p)]
            (.drawImage graphics image (int x) (int y) nil)))
        (finally
          (.setRenderingHint graphics RenderingHints/KEY_INTERPOLATION
                             (or old RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)))))))

(def ^:private ripple-color (Color. 160 187 158 56))

(defn draw-ripples! [^Graphics2D graphics {:keys [x y width height]} phase]
  (when (and (pos? phase) (< y 3648))
    (.setColor graphics ripple-color)
    (doseq [cy (range (max 0 (quot (long y) 320)) (inc (quot (long (+ y height -1)) 320)))
            cx (range (max 0 (quot (long x) 320)) (inc (quot (long (+ x width -1)) 320)))
            {u :x v :y cycle :phase} (water-sites-by-chunk cx cy)
            :when (and (<= (- x 32) u (+ x width)) (<= (- y 32) v (+ y height)))
            :let [step (mod (+ (quot phase 3) cycle) 37)]
            :when (< step 13)]
      (let [n (+ 4 step)]
        (.drawArc graphics (int (- (+ u 15) (quot n 2))) (int (+ v 19))
                  (int n) (int (quot n 3)) 22 144)
        (.fillRect graphics (int (+ u 8 (quot n 2))) (int (+ v 28)) 4 1)))))
