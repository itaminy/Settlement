(ns settlement.config)

(def visual-profile (System/getProperty "settlement.world.version" "7.3.2"))
(def settlement-design? (= "7.3.2" visual-profile))
(def architecture-integrated? (or settlement-design? (= "7.3.1" visual-profile)))
(def final-polish? (or architecture-integrated? (= "7.2" visual-profile)))
(def wetlands? (or final-polish? (= "7.2.4" visual-profile)))
(def meadows? (or wetlands? (= "7.2.3" visual-profile)))
(def forest-integrated? (or meadows? (= "7.2.2" visual-profile)))
(def forest-overhaul? (or forest-integrated? (= "7.2.1" visual-profile)))
(def world-version (if forest-overhaul? "7.1.4" visual-profile))

(def terrain-polish? (contains? #{"7.1.3" "7.1.4"} world-version))

(def release-polish? (= "7.1.4" world-version))

(def world-width 100)
(def world-height 100)
(def world-v7? (contains? #{nil "7.0" "7.1" "7.1.1" "7.1.2" "7.1.3" "7.1.4"} world-version))
(def world-seed
  (if-let [value (System/getenv "SETTLEMENT_WORLD_SEED")]
    (or (parse-long value)
        (throw (ex-info "SETTLEMENT_WORLD_SEED must be an integer" {:value value})))
    592321))
(def tile-size 64)

(def move-animation-ms
  (if-let [value (System/getenv "SETTLEMENT_MOVE_ANIMATION_MS")]
    (let [milliseconds (parse-long value)]
      (when-not (and milliseconds (<= 1 milliseconds 1000))
        (throw (ex-info "Invalid movement animation duration" {:value value})))
      milliseconds)
    220))

(def snapshot-interval-ms 125)

(def bandits {:count 4 :hp 100 :damage 10 :attack-ms 2000 :move-ms 450
              :detect-radius 12 :spawn-delay-ms 60000 :respawn-ms 60000
              :safe-distance 5 :reward {:wood 5 :stone 3}})

(def player-combat {:hp 100 :respawn-ms 15000})

(def bot-timing-ms
  (into {} (for [[kind variable fallback minimum] [[:move "SETTLEMENT_BOT_MOVE_MS" 350 1]
                                                  [:action "SETTLEMENT_BOT_ACTION_MS" 700 700]
                                                  [:after-build "SETTLEMENT_BOT_BUILD_MS" 2000 1]]]
             [kind (if-let [value (System/getenv variable)]
                     (let [milliseconds (parse-long value)]
                       (when-not (and milliseconds (<= minimum milliseconds 60000))
                         (throw (ex-info "Invalid bot timing" {:variable variable :minimum minimum})))
                       milliseconds)
                     fallback)])))

(defn in-bounds? [[x y]]
  (and (<= 0 x) (< x world-width) (<= 0 y) (< y world-height)))
