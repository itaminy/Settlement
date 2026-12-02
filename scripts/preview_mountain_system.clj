(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7.clj"))

(def reference? (some #{"--reference"} *command-line-args*))
(assert (or reference? layout/mountain-region) "Select V7.1.1 on the baked world seed")

(def normal-state scene-state)
(defn stair-state [[_ _ _ {:keys [from direction team]} :as view]]
  (if-not from
    (normal-state view)
    (with-redefs [world/world (ref (world/get-world))]
      (assert (world/add-player 1 (if (= team :red) "Red" "Blue") team))
      (place-actor! 1 from)
      (let [before (:players (world/get-world))
            seed-motion (render/update-character-motion {} before 0)]
        (assert (= :ok (:status (world/move-player-result 1 direction))))
        (let [state (world/get-world)
              motion (render/update-character-motion seed-motion (:players state) 1)]
          (assoc state :players (render/visual-players (:players state) motion
                                                       (+ 1 (quot config/move-animation-ms 2)))))))))

(let [reachable (layout/reachable-cells layout/initial-objects layout/spawn-position)
      nearest (fn [[x y]]
                (first (sort-by (fn [[u v :as p]] [(+ (abs (- x u)) (abs (- y v))) p]) reachable)))
      occlusion-view (render/camera {:x 18 :y 66} 1440 900)
      cliff (first (filter :local-occlusion? (render/scene-sprites layout/initial-objects occlusion-view render/game-scenery)))
      behind (when cliff
               (first (for [y (range 63 70) x (range 13 23)
                            :let [cell [x y] px (- (+ (* 64 x) 32) (:x cliff))
                                  py (- (* 64 (inc y)) (layout/surface-lift cell) 28 (:y cliff))]
                            :when (and (reachable cell)
                                       (<= 0 px (dec (:width cliff)))
                                       (<= 0 py (dec (:height cliff)))
                                       (> (unsigned-bit-shift-right
                                           (.getRGB ^BufferedImage (:image cliff) px py) 24) 160))]
                        cell)))
      scene (fn [name center actor] [name center (when actor (nearest actor))])
      views [(scene "03-forest-transition" [13 51] [12 50])
             (scene "04-low-spurs" [11 56] [10 53])
             (scene "05-mid-ridge" [19 60] [19 59])
             (scene "06-snowy-peaks" [16 91] nil)
             (scene "07-long-ridge" [23 94] nil)
             (scene "08-ridge-junction" [31 88] nil)
             (scene "09-valley" [19 68] nil)
             (scene "10-player-in-valley" [18 66] [17 66])
             (scene "11-pass" [34 79] nil)
             (scene "12-player-in-pass" [34 79] [34 79])
             (scene "13-plateau" [10 55] nil)
             ["14-ascent" [10 54] nil {:from [10 54] :direction :down :team :blue}]
             (scene "15-player-on-plateau" [36 73] [36 74])
             (scene "16-mountain-camp" [10 64] [10 64])
             (scene "17-mountain-lake" [27 71] nil)
             (scene "18-waterfall" [32 67] nil)
             (scene "19-west-edge" [5 77] [2 76])
             (scene "20-south-edge" [19 97] nil)
             (scene "21-river-transition" [41 67] nil)
             (scene "22a-v711-comparison" [27 70] nil)
             ["23-descent" [36 72] nil {:from [36 74] :direction :up :team :blue}]
             ["24-red-on-stairs" [10 54] nil {:from [10 54] :direction :down :team :red}]
             (scene "in-front-of-rock" [13 53] [13 51])
             (scene "behind-rock" [18 66] (or behind [17 66]))]]
  (binding [*output* (io/file "docs/previews/world_v7_1_1")]
    (if reference?
      (capture-scenes! "Settlement | World V7.0" [["22b-v70-comparison" [27 70] nil]] #{})
      (with-redefs [scene-state stair-state]
        (capture-scenes! "Settlement | World V7.1.1" views (set *command-line-args*))))
    (when-not (seq *command-line-args*)
      (overview! "01-world-overview" [0 0 6400 6400])
      (overview! "02-southwest-overview" [0 3200 3200 6400])
      (let [image (ImageIO/read (io/file *output* "02-southwest-overview.png"))
            g (.createGraphics image)]
        (try
          (doseq [[cells color] [[(:walls layout/mountain-region) (java.awt.Color. 90 24 28 130)]
                                 [layout/road-cells (java.awt.Color. 255 220 126 160)]
                                 [(:landings layout/mountain-region) (java.awt.Color. 38 190 165 210)]]
                  [x y] cells
                  :when (and (< x 50) (>= y 50))]
            (.setColor g color)
            (.fillRect g (* x 16) (* (- y 50) 16) 16 16))
          (ImageIO/write image "png" (io/file *output* "25-route-collisions.png"))
          (finally (.dispose g)))))))
(shutdown-agents)
